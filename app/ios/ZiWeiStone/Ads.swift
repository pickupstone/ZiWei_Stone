import GoogleMobileAds
import UIKit

/// 獎勵廣告：使用者自己按「看廣告解鎖」才播。
/// 只請求非個人化廣告（npa=1），不跳追蹤授權、不讀 IDFA；不傳任何命盤或生辰資料。
@MainActor
final class Ads: NSObject, FullScreenContentDelegate {
    static let shared = Ads()

    /// 獎勵廣告單元 ID：目前是 Google 官方測試 ID，上架前換成你自己的（見 README）
    static let rewardedUnitID = "ca-app-pub-3940256099942544/1712485313"

    private var ad: RewardedAd?
    private var loading = false
    private var waiters: [() -> Void] = []
    private var earned = false
    private var completion: ((String) -> Void)?

    func start() {
        MobileAds.shared.start(completionHandler: nil)
        load()
    }

    private func makeRequest() -> Request {
        let request = Request()
        let extras = Extras()
        extras.additionalParameters = ["npa": "1"]
        request.register(extras)
        return request
    }

    private func load() {
        guard ad == nil, !loading else { return }
        loading = true
        RewardedAd.load(with: Self.rewardedUnitID, request: makeRequest()) { [weak self] ad, error in
            NSLog("ZWAD load %@", ad != nil ? "ok" : "failed \(error?.localizedDescription ?? "")")
            Task { @MainActor in
                guard let self else { return }
                self.loading = false
                self.ad = ad
                ad?.fullScreenContentDelegate = self
                let w = self.waiters; self.waiters = []
                w.forEach { $0() }
            }
        }
    }

    /// 結果：reward（看完）、closed（沒看完就關）、unavailable（離線或沒有廣告，網頁端會直接放行）
    func show(from vc: UIViewController, completion: @escaping (String) -> Void) {
        guard self.completion == nil else { return }   // 正在播
        if let ad {
            present(ad, from: vc, completion: completion)
            return
        }
        // 還在載入：最多等 8 秒
        var done = false
        waiters.append { [weak self] in
            guard !done else { return }; done = true
            if let self, let ad = self.ad { self.present(ad, from: vc, completion: completion) } else { completion("unavailable") }
        }
        load()
        DispatchQueue.main.asyncAfter(deadline: .now() + 8) {
            guard !done else { return }; done = true
            completion("unavailable")
        }
    }

    private func present(_ ad: RewardedAd, from vc: UIViewController, completion: @escaping (String) -> Void) {
        earned = false
        self.completion = completion
        ad.present(from: vc) { [weak self] in self?.earned = true }
    }

    private func finish(_ result: String) {
        let c = completion; completion = nil
        ad = nil
        c?(result)
        load()   // 預先載下一支
    }

    nonisolated func adDidDismissFullScreenContent(_ ad: FullScreenPresentingAd) {
        Task { @MainActor in self.finish(self.earned ? "reward" : "closed") }
    }

    nonisolated func ad(_ ad: FullScreenPresentingAd, didFailToPresentFullScreenContentWithError error: Error) {
        Task { @MainActor in self.finish("unavailable") }
    }
}
