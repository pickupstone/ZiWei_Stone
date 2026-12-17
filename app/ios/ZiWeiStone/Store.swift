import StoreKit
import UIKit

/// 去廣告方案：Apple「非續訂型訂閱」，一次購買、到期不自動扣款。
/// 到期日不存在本機，每次都從 Apple 的交易紀錄算（換手機、重裝都能恢復）。
/// 優惠碼（例：免費一年）在 App Store Connect 對 zw.noads.12m 建立，兌換後一樣是一筆交易。
@MainActor
final class Store {
    static let shared = Store()

    /// 商品代號 → 月數
    static let months: [String: Int] = ["zw.noads.6m": 6, "zw.noads.12m": 12]

    private(set) var products: [Product] = []
    /// 狀態改變時通知網頁：(去廣告到期時間 ms, 是否剛購買)
    var onChange: ((Double, Bool) -> Void)?
    private var updatesTask: Task<Void, Never>?

    func start() {
        guard updatesTask == nil else { return }
        // 其他裝置買的、優惠碼在 App Store 兌換的、家長核准後完成的交易，都從這裡進來
        updatesTask = Task { [weak self] in
            for await result in Transaction.updates {
                if case .verified(let t) = result { await t.finish() }
                await self?.publish(fromPurchase: true)
            }
        }
        Task { await publish(fromPurchase: false) }
    }

    func loadProducts() async -> [Product] {
        if products.isEmpty {
            products = (try? await Product.products(for: Array(Self.months.keys))) ?? []
        }
        return products
    }

    /// 依購買時間排序後疊加：到期前再買，天數往後接。
    func premiumUntil() async -> Date? {
        var list: [Transaction] = []
        for await result in Transaction.all {
            guard case .verified(let t) = result, t.revocationDate == nil, Self.months[t.productID] != nil else { continue }
            list.append(t)
        }
        list.sort { $0.purchaseDate < $1.purchaseDate }
        var until: Date?
        for t in list {
            let start = max(until ?? t.purchaseDate, t.purchaseDate)
            until = Calendar(identifier: .gregorian).date(byAdding: .month, value: Self.months[t.productID]!, to: start)
        }
        return until
    }

    func publish(fromPurchase: Bool) async {
        let ms = (await premiumUntil()).map { $0.timeIntervalSince1970 * 1000 } ?? 0
        onChange?(ms, fromPurchase)
    }

    /// 回傳要顯示給使用者的訊息；nil 表示成功
    func buy(_ id: String) async -> String? {
        guard let product = await loadProducts().first(where: { $0.id == id }) else {
            return "暫時連不上 App Store，請稍後再試"
        }
        do {
            switch try await product.purchase() {
            case .success(let verification):
                guard case .verified(let t) = verification else { return "這筆購買無法驗證，請稍後按「恢復購買」" }
                await t.finish()
                await publish(fromPurchase: true)
                return nil
            case .userCancelled:
                return ""
            case .pending:
                return "購買等待核准中，核准後會自動生效"
            @unknown default:
                return ""
            }
        } catch {
            return "購買沒有完成：\(error.localizedDescription)"
        }
    }

    func restore() async -> String {
        do { try await AppStore.sync() } catch { return "沒有完成恢復：\(error.localizedDescription)" }
        let until = await premiumUntil()
        await publish(fromPurchase: false)
        if let until, until > Date() {
            let f = DateFormatter(); f.dateFormat = "yyyy/M/d"
            return "已恢復，去廣告到 \(f.string(from: until))"
        }
        return "沒有找到有效的去廣告方案"
    }

    func presentRedeem(from view: UIView?) {
        guard let scene = view?.window?.windowScene else { return }
        Task { try? await AppStore.presentOfferCodeRedeemSheet(in: scene) }
    }
}
