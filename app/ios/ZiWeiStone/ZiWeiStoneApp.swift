import SwiftUI

@main
struct ZiWeiStoneApp: App {
    init() {
        Ads.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            ZStack {
                Color(uiColor: .appBackground).ignoresSafeArea()
                WebContainer()
            }
        }
    }
}

extension UIColor {
    /// 與網頁的 --bg 相同：淺色 #faf8f4、深色 #16151a
    static let appBackground = UIColor { trait in
        trait.userInterfaceStyle == .dark
            ? UIColor(red: 0x16/255, green: 0x15/255, blue: 0x1a/255, alpha: 1)
            : UIColor(red: 0xfa/255, green: 0xf8/255, blue: 0xf4/255, alpha: 1)
    }
}
