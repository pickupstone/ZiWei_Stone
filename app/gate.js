// ===== App 版：深入內容看廣告解鎖／去廣告方案 =====
// 只注入 App 版（make_app_html.py），網站版不受影響。
// 原則：排盤、每日盤勢、占卜結果、測驗作答免費；深入解析先顯示前段，
// 看一支獎勵廣告解鎖 1 小時；買了去廣告方案就全部直接看。
// 生辰與任何輸入內容都不會傳給原生端或廣告 SDK：這裡送出去的訊息只有
// {t:'ad'|'products'|'buy'|'restore'|'redeem'|'state', id?:商品代號}。
(function () {
  'use strict';
  var HOUR = 3600 * 1000;
  var PRODUCTS = [
    { id: 'zw.noads.6m', title: '去廣告半年', price: 'NT$99' },
    { id: 'zw.noads.12m', title: '去廣告一年', price: 'NT$150' }
  ];
  // [選擇器, 預覽高度(px), 要完整露出的圖（選填）]
  var RULES = [
    ['#int', 360],            // 整合詳解
    ['#askOut', 200],         // 問命盤
    ['#fullOut', 200],        // 完整命書
    ['#lnOut', 260],          // 流年詳批
    ['#geju', 320],           // 格局
    ['#natal', 320],          // 本命解說
    ['#bazi', 620],           // 八字：四柱表免費，後段解析上鎖
    ['#west', 620],           // 星座：星盤免費，後段解析上鎖
    ['#hpOut', 260],          // 合盤
    ['#tout', 420, 'svg,img'],  // 塔羅：牌面免費，解讀上鎖
    ['#lrOut', 320], ['#qmOut', 320], ['#tyOut', 320],
    ['#zrOut', 300],          // 擇日
    ['#fsOut', 380],          // 風水
    ['#hlOut', 320],          // 河洛理數
    ['#nmOut', 360],          // 姓名詳細分析、改名、取名
    ['#hdOut', 460, 'svg'],   // 人類圖：圖免費，解析上鎖
    ['#mbtiOut', 280], ['#ennOut', 280], ['#discOut', 280]
  ];
  var LOCK_CLICKS = ['cardDl', 'cardShare'];   // 命理圖卡下載／分享

  var st = { premiumUntil: 0, adUntil: 0, products: PRODUCTS.slice(), busy: false };
  try { st.adUntil = +localStorage.getItem('zwAdUntil') || 0; } catch (e) {}

  function native() {
    if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.zw) return 'ios';
    if (window.AndroidBridge && window.AndroidBridge.zw) return 'android';
    return '';
  }
  function post(m) {
    try {
      var n = native();
      if (n === 'ios') window.webkit.messageHandlers.zw.postMessage(m);
      else if (n === 'android') window.AndroidBridge.zw(JSON.stringify(m));
      return !!n;
    } catch (e) { return false; }
  }
  function isOpen() { return Date.now() < Math.max(st.premiumUntil, st.adUntil); }
  function fmt(ms) { var d = new Date(ms); return d.getFullYear() + '/' + (d.getMonth() + 1) + '/' + d.getDate(); }
  function hm(ms) { var d = new Date(ms); return d.getHours() + ':' + ('0' + d.getMinutes()).slice(-2); }

  var css = document.createElement('style');
  css.textContent =
    '.zw-lock{position:relative;overflow:hidden}' +
    '.zw-gate{position:absolute;left:0;right:0;bottom:0;padding:70px 12px 14px;text-align:center;' +
    'background:linear-gradient(to bottom,rgba(0,0,0,0),var(--card) 45%);z-index:5}' +
    '.zw-gate b{display:block;margin-bottom:8px}' +
    '.zw-gate button,.zw-sheet button{margin:4px;padding:10px 14px;border-radius:10px;font-size:15px}' +
    '.zw-mask{position:fixed;inset:0;background:rgba(0,0,0,.45);z-index:1000;display:flex;align-items:flex-end;justify-content:center}' +
    '.zw-sheet{background:var(--card);color:var(--ink);width:100%;max-width:520px;border-radius:16px 16px 0 0;' +
    'padding:16px 16px calc(16px + env(safe-area-inset-bottom));box-shadow:0 -4px 20px rgba(0,0,0,.2)}' +
    '.zw-sheet h3{margin:0 0 6px}' +
    '.zw-plan{display:flex;justify-content:space-between;align-items:center;width:100%;text-align:left}' +
    '.zw-toast{position:fixed;left:50%;bottom:calc(24px + env(safe-area-inset-bottom));transform:translateX(-50%);' +
    'background:#333;color:#fff;padding:10px 16px;border-radius:20px;z-index:1100;font-size:14px;max-width:90%}';
  document.head.appendChild(css);

  function toast(t) {
    var el = document.createElement('div');
    el.className = 'zw-toast'; el.textContent = t;
    document.body.appendChild(el);
    setTimeout(function () { el.remove(); }, 3200);
  }

  function gateHTML() {
    return '<b>以下是深入解析</b>' +
      '<button type="button" class="primary zw-ad">▶ 看一支廣告，解鎖 1 小時</button>' +
      '<button type="button" class="zw-plans">去廣告方案</button>' +
      '<div class="small mute" style="margin-top:6px">解鎖後 1 小時內，所有深入內容都能看</div>';
  }

  // ---- 上鎖／解鎖 ----
  var applying = false;
  function apply() {
    applying = true;
    var open = isOpen();
    RULES.forEach(function (r) {
      var el = document.querySelector(r[0]);
      if (!el) return;
      var gate = null;
      for (var i = 0; i < el.children.length; i++) if (el.children[i].classList.contains('zw-gate')) gate = el.children[i];
      var textLen = (el.textContent || '').length - (gate ? gate.textContent.length : 0);
      var need = !open && textLen > 300;
      if (need) {
        if (!el.classList.contains('zw-lock')) el.classList.add('zw-lock');
        var h = r[1];
        if (r[2] && el.offsetParent) {   // 讓圖整張露出，再多留一點文字
          var top = el.getBoundingClientRect().top, figs = el.querySelectorAll(r[2]);
          for (var k = 0; k < figs.length; k++) h = Math.max(h, figs[k].getBoundingClientRect().bottom - top + 260);
        }
        if (el.style.maxHeight !== h + 'px') el.style.maxHeight = h + 'px';
        if (!gate) {
          gate = document.createElement('div');
          gate.className = 'zw-gate';
          gate.innerHTML = gateHTML();
          el.appendChild(gate);
        }
      } else {
        if (el.classList.contains('zw-lock')) { el.classList.remove('zw-lock'); el.style.maxHeight = ''; }
        if (gate) gate.remove();
      }
    });
    applying = false;
  }
  var queued = false;
  function schedule() {
    if (applying || queued) return;
    queued = true;
    (window.requestAnimationFrame || setTimeout)(function () { queued = false; apply(); });
  }
  new MutationObserver(schedule).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['class'] });
  setInterval(function () { if (!isOpen()) schedule(); else apply(); }, 30000); // 1 小時到期後自動重新上鎖

  // ---- 去廣告方案（付費畫面）----
  var sheet = null;
  function closeSheet() { if (sheet) { sheet.remove(); sheet = null; } }
  function renderSheet() {
    if (!sheet) return;
    var now = Date.now();
    var status = st.premiumUntil > now
      ? '<p class="small" style="color:var(--lu)">已去廣告，到 ' + fmt(st.premiumUntil) + '。到期前再買會往後接。</p>'
      : st.adUntil > now
        ? '<p class="small mute">廣告解鎖中，到今天 ' + hm(st.adUntil) + '。</p>'
        : '<p class="small mute">排盤、每日盤勢、占卜結果都免費；深入解析可以看廣告解鎖，或買去廣告方案直接看。</p>';
    var plans = st.products.map(function (p) {
      return '<button type="button" class="zw-buy zw-plan" data-id="' + p.id + '"' + (st.busy ? ' disabled' : '') +
        '><span>' + p.title + '<br><span class="small mute">一次購買，到期不自動扣款</span></span><b>' + p.price + '</b></button>';
    }).join('');
    sheet.querySelector('.zw-sheet').innerHTML =
      '<h3>去廣告方案</h3>' + status + plans +
      '<div class="row" style="margin-top:6px;flex-wrap:wrap">' +
      '<button type="button" class="zw-redeem">輸入優惠碼</button>' +
      '<button type="button" class="zw-restore">恢復購買</button>' +
      (st.premiumUntil > now ? '' : '<button type="button" class="zw-ad">看廣告解鎖 1 小時</button>') +
      '<button type="button" class="zw-close">關閉</button></div>' +
      '<p class="small mute" style="margin-top:8px">付款由 ' + (native() === 'android' ? 'Google Play' : 'App Store') +
      ' 處理，本 App 不會看到你的付款資料。命盤與生辰不會傳給廣告商。</p>';
  }
  function openSheet() {
    closeSheet();
    sheet = document.createElement('div');
    sheet.className = 'zw-mask';
    sheet.innerHTML = '<div class="zw-sheet" role="dialog" aria-label="去廣告方案"></div>';
    sheet.addEventListener('click', function (e) { if (e.target === sheet) closeSheet(); });
    document.body.appendChild(sheet);
    renderSheet();
    post({ t: 'products' });
  }

  function watchAd() {
    if (st.busy) return;
    if (!post({ t: 'ad' })) { onAd('unavailable'); return; }
    st.busy = true; renderSheet();
    setTimeout(function () { if (st.busy) { st.busy = false; renderSheet(); } }, 60000);
  }

  // 一律用事件委派，網頁重新產生內容也不會掉
  document.addEventListener('click', function (e) {
    var t = e.target && e.target.closest ? e.target.closest('button,a') : null;
    if (!t) return;
    if (LOCK_CLICKS.indexOf(t.id) >= 0 && !isOpen()) {
      e.preventDefault(); e.stopImmediatePropagation();
      openSheet(); return;
    }
    var c = t.classList;
    if (c.contains('zw-ad')) { e.preventDefault(); watchAd(); }
    else if (c.contains('zw-plans') || c.contains('zw-open-plans')) { e.preventDefault(); openSheet(); }
    else if (c.contains('zw-buy')) { e.preventDefault(); if (!st.busy) { st.busy = true; renderSheet(); if (!post({ t: 'buy', id: t.dataset.id })) { st.busy = false; renderSheet(); toast('這個版本無法購買'); } } }
    else if (c.contains('zw-redeem')) { e.preventDefault(); if (!post({ t: 'redeem' })) toast('這個版本無法輸入優惠碼'); }
    else if (c.contains('zw-restore')) { e.preventDefault(); if (post({ t: 'restore' })) toast('正在向商店查詢購買紀錄…'); }
    else if (c.contains('zw-close')) { e.preventDefault(); closeSheet(); }
  }, true);

  // ---- 原生端回呼 ----
  function onAd(result) {
    st.busy = false;
    if (result === 'reward' || result === 'unavailable') {
      st.adUntil = Date.now() + HOUR;
      try { localStorage.setItem('zwAdUntil', String(st.adUntil)); } catch (e) {}
      toast(result === 'reward' ? '已解鎖，1 小時內深入內容都能看' : '目前沒有廣告可播，先免費開放 1 小時');
      closeSheet();
    } else if (result === 'closed') {
      toast('廣告沒看完，還沒解鎖');
    }
    renderSheet(); apply();
  }
  window.ZW_PAY = {
    onState: function (s) {
      var before = st.premiumUntil;
      st.premiumUntil = +(s && s.premiumUntil) || 0;
      st.busy = false;
      if (st.premiumUntil > Date.now() && st.premiumUntil !== before && before >= 0 && s && s.fromPurchase) {
        toast('感謝支持！已去廣告到 ' + fmt(st.premiumUntil));
        closeSheet();
      }
      renderSheet(); apply();
    },
    onProducts: function (list) {
      if (list && list.length) {
        var byId = {};
        list.forEach(function (p) { byId[p.id] = p; });
        st.products = PRODUCTS.map(function (p) { var q = byId[p.id]; return q ? { id: p.id, title: p.title, price: q.price || p.price } : p; });
      }
      renderSheet();
    },
    onAdResult: onAd,
    onMsg: function (t) { st.busy = false; renderSheet(); if (t) toast(t); }
  };

  // 首頁加一張「去廣告方案」卡片
  function homeCard() {
    var home = document.getElementById('tab-home');
    if (!home || home.querySelector('.zw-home')) return;
    var d = document.createElement('div');
    d.className = 'card zw-home';
    d.innerHTML = '<b>去廣告方案</b><p class="small mute" style="margin:4px 0 8px">排盤免費。深入解析可看廣告解鎖 1 小時，或買半年／一年直接看；也可以輸入優惠碼。</p>' +
      '<button type="button" class="zw-open-plans">查看方案</button>';
    home.appendChild(d);
  }
  new MutationObserver(function () { homeCard(); }).observe(document.documentElement, { childList: true, subtree: true });

  function start() { homeCard(); apply(); post({ t: 'state' }); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
