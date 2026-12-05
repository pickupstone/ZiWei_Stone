# 紫微石 Android App

原生 Kotlin＋WebView，把網站整包放進 APK 的 assets，**沒有網路權限**，完全離線。

- 「下載圖片」會存到相簿的「圖片／紫微石」資料夾，並跳出分享選單。
- GitHub 等外部連結交給瀏覽器開啟。
- minSdk 29（Android 10 以上），targetSdk 36（Android 16，符合 Google Play 目前的要求）。

## 雲端自動建置

每次推送 `app/` 或 `index.html` 到 main，GitHub Actions 會自動：

1. 用 `app/make_app_html.py` 從網站版產生 App 版網頁（拿掉計數、改隱私文字）。
2. 建置 debug APK 與未簽名的 release AAB。
3. 開 Android 14 模擬器安裝、啟動、截圖（淺色＋深色）。
4. 把結果推到 `ci-android` 分支：`ZiWeiStone-debug.apk` 可以直接下載到 Android 手機安裝測試。

## 自己在電腦上建置

1. 安裝 Android Studio，打開 `app/android` 資料夾。
2. 選單 Build → Build App Bundle(s) / APK(s)。

## 上架 Google Play

1. 註冊 Google Play Console 開發者帳號（一次性費用，需身分驗證）。
2. 產生上傳金鑰（只做一次，**金鑰與密碼務必備份，遺失無法再更新 App**）：
   ```
   keytool -genkeypair -v -keystore ziweistone-upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
3. Android Studio：Build → Generate Signed App Bundle → 選這把金鑰 → 產生 `app-release.aab`。
   （金鑰不要放進 GitHub。之後若要讓 GitHub Actions 自動簽名，可以把金鑰存成 repository secret，再請 Claude 改 workflow。）
4. Play Console 建立應用程式 → 上傳 AAB → 依 `store/上架資料.md` 填寫商店資訊、資料安全性、內容分級。
5. **新的個人開發者帳號**：要先跑「封閉測試」，至少 12 位測試人員連續加入 14 天，才能申請正式上架。
