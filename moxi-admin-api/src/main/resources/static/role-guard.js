/* 角色可见范围。
   五个老页面（收银台、预约、排班、报表、提成）各自复制过一份脚本，没走 app.js，
   权限表如果写在 app.js 里它们就漏掉了。所以单独放这里，谁都要先加载它。

   这里只是「别让人白点一次」的界面层：真正拦人的是后端 SecurityConfig。
   两边要一起改——后端加了限制、这里忘了同步，表现是菜单里有、点开报错。 */
(function () {
  'use strict';

  var ROLE_KEY = 'moxi.cashier.role';

  /* null = 全部可见 */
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

  function allowedPages() { return PAGES_BY_ROLE[role()]; }

  function pageAllowed(path) {
    var list = allowedPages();
    return !list || list.indexOf(path || location.pathname) >= 0;
  }

  /* 技师不该看到营业额 */
  function canSeeMoney() { return role() !== 'THERAPIST'; }

  /* 技师是只读的：排班、项目、库存都只能看 */
  function canEdit() { return role() !== 'THERAPIST'; }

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
    applyNav: applyNav,
    guardPage: guardPage,
    markAuthed: markAuthed,
    KEY: ROLE_KEY
  };

  /* 这个脚本在 <head> 里，比 <body> 先跑：标记赶在首帧之前落下 */
  markAuthed();

  /* 老页面不会自己调 applyNav，这里替它们做。
     导航在登录前就存在于 DOM 里（只是被 #app 藏着），所以现在就过滤没问题。 */
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', applyNav);
  } else {
    applyNav();
  }
})();
