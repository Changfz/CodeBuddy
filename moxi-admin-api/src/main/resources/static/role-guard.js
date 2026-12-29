/* 角色可见范围。
   五个老页面（收银台、预约、排班、报表、提成）各自复制过一份脚本，没走 app.js，
   权限表如果写在 app.js 里它们就漏掉了。所以单独放这里，谁都要先加载它。

   这里只是「别让人白点一次」的界面层：真正拦人的是后端 SecurityConfig。
   两边要一起改——后端加了限制、这里忘了同步，表现是菜单里有、点开报错。 */
(function () {
  'use strict';

  /* 未登录统一去 3D 登录页，不再在每个页面里各画一套登录框 */
  var path = location.pathname;
  if (path !== '/login.html') {
    var hasToken = false;
    try { hasToken = !!sessionStorage.getItem('moxi.cashier.token'); } catch (e) { /* 忽略 */ }
    if (!hasToken) {
      var next = path + location.search;
      location.replace('/login.html' + (next && next !== '/' && next !== '/index.html'
        ? '?next=' + encodeURIComponent(next) : ''));
      return;
    }
  }

  var ROLE_KEY = 'moxi.cashier.role';

  /* 权限码与可见页面缓存。
     以前这里是第二份权限表（PAGES_BY_ROLE），和后端 SecurityConfig 各写一遍，
     改一处忘一处就出现「菜单里有、点开 403」。现在页面可见性由后端算：
     登录后拉一次 /admin/permissions/mine，把 pages 和 codes 存下来，
     跳页时先按缓存画导航（不等网络，不会闪），拿到新结果再纠正一次。 */
  var PAGES_KEY = 'moxi.perms.pages';
  var CODES_KEY = 'moxi.perms.codes';

  /* 只在拿不到服务端结果时兜底（还没登录、或接口挂了）。
     新环境第一次登录之前用得上，正常流程不会走到这里。 */
  var PAGES_BY_ROLE = {
    ADMIN: null,
    STORE_MANAGER: null,
    CASHIER: ['/index.html', '/cashier.html', '/orders.html', '/appointments.html',
              '/schedule.html', '/members.html', '/recharge.html', '/catalog.html',
              '/inventory.html', '/report.html', '/notices.html'],
    THERAPIST: ['/index.html', '/appointments.html', '/schedule.html',
                '/members.html', '/catalog.html', '/notices.html']
  };

  /* 没登录过就按店长算：真没权限的请求后端会挡，页面不用自己再判一遍 */
  function role() {
    try { return sessionStorage.getItem(ROLE_KEY) || 'ADMIN'; } catch (e) { return 'ADMIN'; }
  }

  function cached(key) {
    try { return JSON.parse(sessionStorage.getItem(key) || 'null'); } catch (e) { return null; }
  }

  function allowedPages() {
    var fromServer = cached(PAGES_KEY);
    if (fromServer) return fromServer;
    return PAGES_BY_ROLE[role()];
  }

  function codes() {
    return cached(CODES_KEY) || null;
  }

  function can(code) {
    var list = codes();
    if (!list) return true;   // 还没拿到：放行，后端会挡
    return list.indexOf(code) >= 0;
  }

  function pageAllowed(path) {
    var list = allowedPages();
    return !list || list.indexOf(path || location.pathname) >= 0;
  }

  /* 和钱有关的页面：报表与提成是工资信息，收银台动的是真钱 */
  var MONEY_CODES = ['report.view', 'commission.view', 'cashier.operate'];
  /* 任何一个「能改」的权限都没有，就是只读岗 */
  var MANAGE_CODES = ['appointment.manage', 'schedule.manage', 'catalog.manage',
                      'notice.send', 'inventory.adjust', 'member.manage'];

  function canSeeMoney() {
    var list = codes();
    if (!list) return role() !== 'THERAPIST';
    return MONEY_CODES.some(function (c) { return list.indexOf(c) >= 0; });
  }

  function canEdit() {
    var list = codes();
    if (!list) return role() !== 'THERAPIST';
    return MANAGE_CODES.some(function (c) { return list.indexOf(c) >= 0; });
  }

  /* 登录后（或权限维护页保存后）把服务端的权限落进缓存并重画导航 */
  function setPermissions(pages, codeList) {
    try {
      sessionStorage.setItem(PAGES_KEY, JSON.stringify(pages || []));
      sessionStorage.setItem(CODES_KEY, JSON.stringify(codeList || []));
    } catch (e) { /* 隐私模式下写不进去，退回按角色兜底 */ }
    applyNav();
  }

  /* 拉一次「我有哪些权限」。失败就当没这回事：导航按缓存画，
     接口该挡的仍然由后端挡，不阻塞页面。 */
  function refreshPermissions() {
    var t = '';
    try { t = sessionStorage.getItem('moxi.cashier.token') || ''; } catch (e) { t = ''; }
    if (!t || !window.fetch) return Promise.resolve(null);
    return fetch('/admin/permissions/mine', {
      headers: { 'Authorization': 'Bearer ' + t }
    }).then(function (res) {
      if (!res.ok) return null;
      return res.json();
    }).then(function (body) {
      if (!body || !body.data) return null;
      setPermissions(body.data.pages, body.data.codes);
      return body.data;
    }).catch(function () { return null; });
  }

  /* 退出登录时把权限缓存一起清掉，否则换账号登录会沿用上一位的菜单 */
  function clearPermissions() {
    try {
      sessionStorage.removeItem(PAGES_KEY);
      sessionStorage.removeItem(CODES_KEY);
    } catch (e) {}
  }


  /* 按角色收起导航里点不开的入口。只做减法：
     导航里本来没有的项不会被加回来，所以页面自己改菜单仍然有效。 */
  function applyNav() {
    var links = Array.prototype.slice.call(
      document.querySelectorAll('nav.sidenav a[href]'));

    var list = allowedPages();
    /* 先全部还原再按角色收起：同一个人退出后换账号登录，
       上一位留下的 hidden 不会自己消失 */
    links.forEach(function (a) { a.hidden = false; });
    if (list) {
      links.forEach(function (a) {
        if (list.indexOf(a.getAttribute('href')) < 0) a.hidden = true;
      });
    }

    /* 分组竖线是画在 a.sys 的左边框上的：第一个可见的 sys 项不该顶一条竖线 */
    var sys = links.filter(function (a) {
      return a.classList.contains('sys') && !a.hidden;
    });
    sys.forEach(function (a, i) { a.style.borderLeft = i === 0 ? '0' : ''; });

    hideEmptyGroups();
  }

  /* 侧栏按「门店/客户/经营/系统」分组。整组都被收起时，
     留着一个小标题会让人以为下面漏了东西，所以标题跟着走。 */
  function hideEmptyGroups() {
    var nav = document.querySelector('nav.sidenav');
    if (!nav) return;
    var nodes = Array.prototype.slice.call(nav.children);
    nodes.forEach(function (el, i) {
      if (!el.classList || !el.classList.contains('nav-group')) return;
      var j = i + 1, any = false;
      while (j < nodes.length && !nodes[j].classList.contains('nav-group')) {
        if (nodes[j].classList.contains('nav-item') && !nodes[j].hidden) { any = true; break; }
        j++;
      }
      el.hidden = !any;
    });
  }

  /* 首帧前把「有没有登录」标到 <html> 上。
     页面脚本要等 app.js 跑完才互换 #gate/#app，那之前浏览器已经画出登录卡片了，
     所以每次跳页都会闪一下登录框。这里只看本地有没有 token：准不准由后端接口说了算，
     标错了最坏是多显示一下空壳，登录表单仍然会被 401 换回来。 */
  function markAuthed() {
    var t = '';
    try { t = sessionStorage.getItem('moxi.cashier.token') || ''; } catch (e) { t = ''; }
    document.documentElement.classList[t ? 'add' : 'remove']('authed');
  }

  /* 直接敲地址进来的：与其给一个全是 403 的空页面，不如送回概览 */
  function guardPage() {
    if (!pageAllowed()) {
      location.replace('/index.html');
      return false;
    }
    return true;
  }

  window.MOXI_ROLE = {
    role: role,
    pageAllowed: pageAllowed,
    canSeeMoney: canSeeMoney,
    canEdit: canEdit,
    can: can,
    codes: codes,
    setPermissions: setPermissions,
    refreshPermissions: refreshPermissions,
    clearPermissions: clearPermissions,
    applyNav: applyNav,
    guardPage: guardPage,
    markAuthed: markAuthed,
    KEY: ROLE_KEY
  };

  /* ===================== 跳页缓冲 ===================== */
  /* 页面是整页重载：点下去到新页画出来之间，浏览器只会干等，
     用户看到的是「点了没反应」。这里点下去立刻在顶上拉一条细进度条，
     走到七成停住；新页一到（本脚本在 <head> 里先跑）补满再淡出。

     放在这里而不是 shell.js：五个老页面不走 app.js，
     只有这个脚本每页都有，而且它在 <head>，赶得上首帧。 */
  var NAV_KEY = 'moxi.nav.at';
  var NAV_TTL = 15000;
  var WATCHDOG = 6000;
  var bar = null;
  var dimTimer = 0;
  var watchdog = 0;

  function navBar() {
    if (bar && bar.parentNode) return bar;
    bar = document.getElementById('navProgress');
    if (!bar) {
      bar = document.createElement('div');
      bar.id = 'navProgress';
      bar.className = 'nav-progress';
      bar.setAttribute('aria-hidden', 'true');
      document.body.appendChild(bar);
    }
    return bar;
  }

  /* 点了链接，但还没离开这一页 */
  function startNav() {
    var el = navBar();
    el.classList.remove('done', 'out');
    /* 先量一帧 0 宽再给 70%，否则宽度过渡不会触发，条子是直接蹦出来的 */
    el.style.width = '0';
    el.classList.add('on');
    void el.offsetWidth;
    el.style.width = '70%';
    try { sessionStorage.setItem(NAV_KEY, String(Date.now())); } catch (e) {}

    /* 本地跳转常常 100ms 内就完成，立刻变暗反而像闪了一下；
       所以慢到 150ms 还没走，才让内容区退一格。 */
    clearTimeout(dimTimer);
    dimTimer = setTimeout(function () {
      var app = document.getElementById('app');
      if (app) app.classList.add('leaving');
    }, 150);

    /* 兜底：新页正常会立刻顶掉这一页，脚本根本没机会跑完这个定时器。
       它真跑到了，说明这次跳转没发生（被拦、目标变成下载、或同页锚点），
       那就自己收场，别把「正在加载」永远挂在屏幕上。 */
    clearTimeout(watchdog);
    watchdog = setTimeout(cancelNav, WATCHDOG);
  }

  /* 新页跑起来了：把条子补满、淡掉，并清掉上一位留下的状态 */
  function finishNav() {
    clearTimeout(dimTimer);
    clearTimeout(watchdog);
    var app = document.getElementById('app');
    if (app) app.classList.remove('leaving');

    var at = 0;
    try { at = parseInt(sessionStorage.getItem(NAV_KEY) || '0', 10) || 0; } catch (e) { at = 0; }
    try { sessionStorage.removeItem(NAV_KEY); } catch (e) {}
    /* 浏览器后退/直接敲地址进来时没有起点，不该凭空冒一条进度条 */
    if (!at || Date.now() - at > NAV_TTL) return;

    /* 接着旧页那根 70% 的条子继续走，不要从 0 重新长一遍：
       先把宽度无动画地摆到 70%，下一帧再交给 CSS 过渡补到 100%。 */
    var el = navBar();
    el.classList.remove('done');
    el.classList.add('on');
    el.style.transition = 'none';
    el.style.width = '70%';
    void el.offsetWidth;
    el.style.transition = '';
    el.classList.add('done');
    el.style.width = '100%';

    /* 补满后先亮着停一下再淡掉，让人看见「走完了」而不是一闪而过 */
    setTimeout(function () { el.classList.add('out'); }, 220);
    setTimeout(function () {
      /* 回到初始态：条子已经淡没了，这时把宽度归零不会被看见 */
      el.classList.remove('on', 'done', 'out');
      el.style.width = '0';
    }, 520);
  }

  /* 统一跳转入口：location.href 不会触发点击事件，走这里才有进度条 */
  function go(url) {
    startNav();
    location.href = url;
  }

  /* 点了但没走成（下载、404、浏览器拦了）：把条子和退格都收回来，
     否则页面会一直半透明地停在那里，看着像卡死。 */
  function cancelNav() {
    clearTimeout(dimTimer);
    clearTimeout(watchdog);
    var app = document.getElementById('app');
    if (app) app.classList.remove('leaving');
    var el = document.getElementById('navProgress');
    if (el) { el.classList.remove('on', 'done', 'out'); el.style.width = '0'; }
    try { sessionStorage.removeItem(NAV_KEY); } catch (e) {}
  }

  /* 后退回来时页面是从 bfcache 里直接抬出来的，脚本不会重跑，
     上一轮留下的进度条状态得在这里抹掉。 */
  addEventListener('pageshow', function (e) {
    if (e.persisted) cancelNav();
  });

  /* 同源链接一律接管：侧栏、标签、页内「去收银台」按钮都走这条路。
     带修饰键（新标签页打开）和 target=_blank 的不拦，那是用户明确要开新页。

     监听挂在冒泡阶段（不是捕获）：页面自己的点击处理可能 preventDefault
     把链接改成打开抽屉之类，那种情况不该拉进度条。冒泡到 document 时
     defaultPrevented 已经是最终结果了。 */
  document.addEventListener('click', function (e) {
    if (e.defaultPrevented || e.button !== 0) return;
    if (e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
    var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
    if (!a) return;
    if (a.target && a.target !== '_self') return;
    if (a.hasAttribute('download')) return;
    var href = a.getAttribute('href') || '';
    if (!href || href.charAt(0) === '#') return;
    if (a.origin !== location.origin) return;
    if (!/\.html(\?|$)/.test(a.pathname)) return;
    startNav();
  });

  window.MOXI_NAV = { start: startNav, finish: finishNav, go: go, cancel: cancelNav };

  /* 这个脚本在 <head> 里，比 <body> 先跑：标记赶在首帧之前落下 */
  markAuthed();

  /* 老页面不会自己调 applyNav，这里替它们做。
     导航在登录前就存在于 DOM 里（只是被 #app 藏着），所以现在就过滤没问题。

     先用缓存画一遍（不发请求，首帧就有正确的菜单），再向后端要一次真值。
     权限被改过的话，这次纠正会顺手把菜单改对，用户不用重新登录。 */
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function () {
      applyNav();
      finishNav();
      refreshPermissions();
    });
  } else {
    applyNav();
    finishNav();
    refreshPermissions();
  }
})();
