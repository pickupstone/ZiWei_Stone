# 紫微石 iOS App：建置與上架步驟

這個資料夾是一個可以直接用 Xcode 打開的原生 iOS 專案（SwiftUI＋WKWebView），把網站版整包放進 App 裡，**完全離線**運作：

- 命理計算不連網、沒有帳號與分析工具（網站版的 GoatCounter 計數已拿掉）。深入解析看廣告解鎖或買去廣告方案，設定見 `app/廣告與付費設定.md`。
- 網頁裡的「下載圖片」在 App 內改成 iOS 分享面板，可以存到照片、傳 LINE。
- GitHub 等外部連結會用 Safari 開啟。

```
ZiWeiStone/
├─ ZiWeiStone.xcodeproj        ← 用 Xcode 打開這個
└─ ZiWeiStone/
   ├─ ZiWeiStoneApp.swift      App 進入點
   ├─ WebContainer.swift       WKWebView、分享面板、外部連結
   ├─ index.html               App 版網頁（離線、無計數）
   ├─ PrivacyInfo.xcprivacy    隱私資訊清單（不追蹤、不收集）
   └─ Assets.xcassets          App 圖示（1024×1024）
AppStore/
├─ 上架資料.md                  名稱、副標題、關鍵字、描述、審查備註、隱私標籤
└─ screenshots/                 6.9 吋 iPhone 截圖 5 張（1320×2868）
```

## 雲端自動建置（不用自己的 Mac 也能確認）

每次推送 `app/` 或 `index.html` 到 main，GitHub Actions 會在雲端 Mac（macOS 15、Xcode 16.4）自動：

1. 用 `app/make_app_html.py` 從網站版產生 App 版網頁。
2. 建置 iOS 模擬器版與實機 arm64 Release 版（不簽名）。
3. 開 iPhone 模擬器安裝、啟動、截圖（淺色＋深色），收集 App 日誌。
4. 把結果推到 `ci-ios` 分支。

真正上架時仍需要用你的 Apple 開發者帳號簽名，這一步要在 Mac 的 Xcode 做，或之後把憑證放進 GitHub secrets 改成自動上傳到 TestFlight。

## 你需要準備

1. 一台 Mac，裝好最新版 Xcode（App Store 免費下載）。
2. Apple Developer Program 會員（個人身分即可，年費制），用來簽名與上架。
3. 一支 iPhone（可選，用來實機測試）。

## 第一步：在 Xcode 跑起來

1. 打開 `app/ios/ZiWeiStone.xcodeproj`。
2. 左側點最上面的 **ZiWeiStone**（藍色圖示）→ TARGETS 選 **ZiWeiStone** → **Signing & Capabilities**：
   - Team：選你的開發者帳號。
   - Bundle Identifier：預設是 `com.pickupstone.ziweistone`，可以改成你自己的（例如 `tw.你的名字.ziweistone`），**上架後就不能改**。
3. 上方選一台模擬器（例如 iPhone 17 Pro）→ 按 ▶ 執行。
4. 檢查：排盤、各分頁、命理圖卡「下載圖片」會跳出分享面板、深色模式。

> 專案使用 Xcode 16 起的「同步資料夾」格式；ZiWeiStone 資料夾裡的檔案會自動加進專案，不用手動拖。

## 第二步：建立 App Store Connect 項目

1. 到 App Store Connect → 我的 App → ＋ → 新增 App。
2. 平台 iOS、名稱 `紫微石`（或上架資料.md 的備選）、主要語言 繁體中文、Bundle ID 選剛剛那個、SKU 隨意（例如 `ziweistone001`）。
3. 依 `app/ios-appstore/上架資料.md` 填：副標題、描述、關鍵字、支援網址、隱私權政策網址、類別、年齡分級、App 隱私（依 `app/廣告與付費設定.md` 勾選）。
4. 截圖：上傳 `app/ios-appstore/screenshots/` 的 5 張到「6.9 吋 iPhone」。

## 第三步：上傳版本

1. Xcode 上方裝置選 **Any iOS Device (arm64)**。
2. 選單 **Product → Archive**。
3. 完成後在 Organizer 按 **Distribute App → App Store Connect → Upload**。
4. 等 10–30 分鐘處理完，回 App Store Connect 的版本頁，在「建置版本」選它。
5. 出口合規：專案已宣告不使用非豁免加密（`ITSAppUsesNonExemptEncryption = NO`），不會再問。
6. 按「提交審查」。可以先用 TestFlight 給自己和家人測。

## 之後更新網頁內容

網站有新功能時，在 repo 根目錄執行 `python3 app/make_app_html.py`，會同時更新 iOS 與 Android 的 App 版網頁，處理內容：

1. 刪掉結尾 `// 計數：` 那段 GoatCounter 腳本。
2. CSP 的 `img-src` 改成只有 `data:`。
3. 頁尾隱私說明、回饋分頁的文字改成 App 版（不傳送任何資料）。

再到 Xcode 把 **Build**（CURRENT_PROJECT_VERSION）加 1、版本號（MARKETING_VERSION）視情況調整，重新 Archive 上傳。這段可以請 Claude 幫你做成腳本。

## 最大的風險：審查規範 4.3(b)

Apple 把算命類 App 列為飽和類別，審查常以 4.3(b)「Spam」退件，理由是「App 主要提供占星、星座運勢、手相、算命或生肖報告」。降低風險的作法寫在 `AppStore/上架資料.md` 的「審查備註」與「被退件時」兩段。

## 之後若要加 AI 付費詳解

在 iOS App 裡賣數位內容（點數、AI 詳解）原則上**必須用 Apple 的 App 內購買**，不能直接導去綠界付款；Apple 會抽成。台灣區目前沒有可用的外部付款連結方案。網站版維持綠界即可，App 版要另外接 StoreKit。
