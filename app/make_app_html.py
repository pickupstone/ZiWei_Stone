#!/usr/bin/env python3
"""從網站版 index.html 產生 App 版（iOS／Android 共用）：
- 拿掉 GoatCounter 計數腳本，CSP 不允許任何對外連線
- 頁尾隱私說明、回饋分頁改成 App 版說法
用法：python3 app/make_app_html.py   （在 repo 根目錄執行）
"""
import os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
src = open(os.path.join(ROOT, 'index.html'), encoding='utf-8').read()
s = src

a = s.find('<script>\n// 計數：')
if a >= 0:
    b = s.index('</script>', a) + len('</script>')
    s = s[:a] + s[b:]
s = s.replace('img-src data: https://ziweistone.goatcounter.com;', 'img-src data:;')
s = s.replace('<meta name="viewport" content="width=device-width, initial-scale=1">',
              '<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">')
s = s.replace('本站是純前端網頁，沒有伺服器、沒有資料庫；你輸入的生辰與問題只在你自己的瀏覽器裡運算，不會傳送到任何地方。頁面以安全政策（CSP）禁止對外連線，唯一例外是 GoatCounter 計數圖片：只統計瀏覽與功能使用次數，不使用 Cookie，不送出任何你輸入的內容。',
              '本 App 的命理計算完全離線，沒有伺服器、沒有帳號；你輸入的生辰、姓名與問題只在你的手機裡運算，不會傳送到任何地方，關掉 App 就不會留下。頁面以安全政策（CSP）禁止一切對外連線。只有你按「看廣告解鎖」時，才會由 Google AdMob 播放一支非個人化廣告；廣告商會取得裝置與廣告互動等一般資訊，但拿不到你的命盤與生辰。購買去廣告方案由 App Store／Google Play 處理。')
s = s.replace('看完各分頁後，依你自己的感受評分。沒看過的項目留空即可。送出的只有「項目＋分數」（例如「八字：4 分」），不含生日、時辰、問題或任何你輸入的內容，也無法追溯到你。',
              '看完各分頁後，依你自己的感受評分。App 版不會把分數傳送到任何地方，只在這裡幫你算出平均；想讓我們知道，歡迎到商店留下評論，或到下方的 GitHub Issues 留言。')
s = s.replace("'已記下（離線版不會傳送到任何地方）。'", "'已記下（App 版不會傳送到任何地方）。'")

s = s.replace('生辰只在你自己的瀏覽器裡計算，不會上傳、不會儲存；關掉頁面就不會留下。', '生辰只在你的手機裡計算，不會上傳、不會儲存；關掉 App 就不會留下。')
s = s.replace('你自己的瀏覽器裡', '你的手機裡').replace('你的瀏覽器裡', '你的手機裡')

# 深入內容看廣告解鎖／去廣告方案（只在 App 版）
gate = open(os.path.join(ROOT, 'app', 'gate.js'), encoding='utf-8').read()
i = s.rfind('</body>')
s = s[:i] + '<script>\n' + gate + '</script>\n' + s[i:]

problems = [p for p in ['goatcounter.com', 'GoatCounter', '/api/ask', 'sk-ant'] if p in s]
if problems:
    sys.exit('App 版仍含不該有的內容：' + ', '.join(problems))

for out in ['app/ios/ZiWeiStone/index.html', 'app/android/app/src/main/assets/index.html']:
    path = os.path.join(ROOT, out)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, 'w', encoding='utf-8').write(s)
    print('寫入', out, len(s.encode('utf-8')), 'bytes')
