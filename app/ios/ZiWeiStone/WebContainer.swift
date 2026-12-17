import SwiftUI
import WebKit

/// 以 WKWebView 載入 App 內附的 index.html。命理計算完全離線；
/// 只有「看廣告解鎖」與「去廣告方案」會經由原生端連到 AdMob／App Store。
struct WebContainer: UIViewRepresentable {

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let contentController = WKUserContentController()
        contentController.add(context.coordinator, name: "saveFile")
        contentController.add(context.coordinator, name: "zw")

        // 網頁裡的「下載圖片」連結（<a download href="data:...">）在 App 內無法直接下載，
        // 改交給原生分享面板：可「儲存影像」到照片、傳 LINE、存到檔案。
        let script = """
        document.addEventListener('click', function (e) {
          var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
          if (!a) return;
          var href = a.getAttribute('href') || '';
          if (href.indexOf('data:') !== 0) return;
          e.preventDefault();
          window.webkit.messageHandlers.saveFile.postMessage({
            name: a.getAttribute('download') || 'image.png',
            data: href
          });
        }, true);
        """
        contentController.addUserScript(
            WKUserScript(source: script, injectionTime: .atDocumentEnd, forMainFrameOnly: true)
        )

        let config = WKWebViewConfiguration()
        config.userContentController = contentController
        config.dataDetectorTypes = []

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.uiDelegate = context.coordinator
        webView.isOpaque = false
        webView.backgroundColor = .appBackground
        webView.scrollView.backgroundColor = .appBackground
        webView.scrollView.contentInsetAdjustmentBehavior = .automatic
        context.coordinator.webView = webView
        context.coordinator.startStore()

        if let url = Bundle.main.url(forResource: "index", withExtension: "html") {
            webView.loadFileURL(url, allowingReadAccessTo: url.deletingLastPathComponent())
        }
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler {
        weak var webView: WKWebView?

        // 只允許 App 內的本機頁面；外部網址（GitHub 授權聲明、回報問題）交給 Safari 開啟。
        func webView(_ webView: WKWebView,
                     decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard let url = navigationAction.request.url else { decisionHandler(.cancel); return }
            let scheme = url.scheme?.lowercased() ?? ""
            if url.isFileURL || scheme == "about" || scheme == "data" || scheme == "blob" {
                decisionHandler(.allow)
            } else if scheme == "http" || scheme == "https" || scheme == "mailto" {
                UIApplication.shared.open(url)
                decisionHandler(.cancel)
            } else {
                decisionHandler(.cancel)
            }
        }

        #if DEBUG
        // 自動測試用（只在 Debug 版）：以 -zwTestAd 啟動時，載入後直接播一支測試廣告
        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            guard ProcessInfo.processInfo.arguments.contains("-zwTestAd") else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + 8) {
                Task { @MainActor in
                    guard let top = self.topViewController() else { NSLog("ZWAD result no-vc"); return }
                    Ads.shared.show(from: top) { r in NSLog("ZWAD result %@", r); self.js("onAdResult", r) }
                }
            }
        }
        #endif

        // target="_blank" 的連結
        func webView(_ webView: WKWebView,
                     createWebViewWith configuration: WKWebViewConfiguration,
                     for navigationAction: WKNavigationAction,
                     windowFeatures: WKWindowFeatures) -> WKWebView? {
            if let url = navigationAction.request.url,
               ["http", "https"].contains(url.scheme?.lowercased() ?? "") {
                UIApplication.shared.open(url)
            }
            return nil
        }

        func webView(_ webView: WKWebView,
                     runJavaScriptAlertPanelWithMessage message: String,
                     initiatedByFrame frame: WKFrameInfo,
                     completionHandler: @escaping () -> Void) {
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "好", style: .default) { _ in completionHandler() })
            present(alert, orElse: completionHandler)
        }

        func webView(_ webView: WKWebView,
                     runJavaScriptConfirmPanelWithMessage message: String,
                     initiatedByFrame frame: WKFrameInfo,
                     completionHandler: @escaping (Bool) -> Void) {
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "取消", style: .cancel) { _ in completionHandler(false) })
            alert.addAction(UIAlertAction(title: "確定", style: .default) { _ in completionHandler(true) })
            present(alert, orElse: { completionHandler(false) })
        }

        // ---- 去廣告方案／看廣告解鎖（網頁 gate.js ↔ 原生）----
        func startStore() {
            Task { @MainActor in
                Store.shared.onChange = { [weak self] ms, fromPurchase in
                    self?.js("onState", ["premiumUntil": ms, "fromPurchase": fromPurchase])
                }
                Store.shared.start()
            }
        }

        private func js(_ fn: String, _ arg: Any) {
            guard let data = try? JSONSerialization.data(withJSONObject: arg, options: [.fragmentsAllowed]),
                  let json = String(data: data, encoding: .utf8) else { return }
            DispatchQueue.main.async {
                self.webView?.evaluateJavaScript("window.ZW_PAY&&ZW_PAY.\(fn)(\(json))", completionHandler: nil)
            }
        }

        private func handleZW(_ body: [String: Any]) {
            let type = body["t"] as? String ?? ""
            Task { @MainActor in
                let store = Store.shared
                switch type {
                case "state":
                    await store.publish(fromPurchase: false)
                case "products":
                    let list = await store.loadProducts().map { ["id": $0.id, "price": $0.displayPrice] }
                    self.js("onProducts", list)
                case "buy":
                    let msg = await store.buy(body["id"] as? String ?? "")
                    self.js("onMsg", msg ?? "")
                case "restore":
                    self.js("onMsg", await store.restore())
                case "redeem":
                    store.presentRedeem(from: self.webView)
                case "ad":
                    guard let top = self.topViewController() else { self.js("onAdResult", "unavailable"); return }
                    Ads.shared.show(from: top) { result in self.js("onAdResult", result) }
                default:
                    break
                }
            }
        }

        private func topViewController() -> UIViewController? {
            guard var top = webView?.window?.rootViewController else { return nil }
            while let next = top.presentedViewController { top = next }
            return top
        }

        // 收到網頁送來的圖片（data URL）→ 開分享面板
        func userContentController(_ userContentController: WKUserContentController,
                                   didReceive message: WKScriptMessage) {
            if message.name == "zw" {
                if let body = message.body as? [String: Any] { handleZW(body) }
                return
            }
            guard message.name == "saveFile",
                  let body = message.body as? [String: Any],
                  let dataURL = body["data"] as? String,
                  let comma = dataURL.firstIndex(of: ","),
                  dataURL.count < 30_000_000,
                  let data = Data(base64Encoded: String(dataURL[dataURL.index(after: comma)...]))
            else { return }

            var items: [Any] = []
            if let image = UIImage(data: data) {
                items = [image]
            } else {
                let raw = (body["name"] as? String) ?? "file"
                let safeName = raw.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "_")
                let url = FileManager.default.temporaryDirectory.appendingPathComponent(safeName)
                try? data.write(to: url, options: .atomic)
                items = [url]
            }
            let sheet = UIActivityViewController(activityItems: items, applicationActivities: nil)
            if let pop = sheet.popoverPresentationController, let wv = webView {
                pop.sourceView = wv
                pop.sourceRect = CGRect(x: wv.bounds.midX, y: wv.bounds.midY, width: 1, height: 1)
            }
            present(sheet, orElse: {})
        }

        private func present(_ vc: UIViewController, orElse fallback: @escaping () -> Void) {
            guard var top = webView?.window?.rootViewController else { fallback(); return }
            while let next = top.presentedViewController { top = next }
            top.present(vc, animated: true)
        }
    }
}
