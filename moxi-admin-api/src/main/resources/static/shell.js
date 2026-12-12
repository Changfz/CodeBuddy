/* 外壳交互：左侧导航在窄屏变成抽屉，右上角是当前登录人。
   页面只负责渲染自己的内容，这几件事不该各页抄一遍。 */
(function () {
  'use strict';

  var NAME_KEY = 'moxi.cashier.name';
  var ROLE_KEY = 'moxi.cashier.role';
  var TOKEN_KEY = 'moxi.cashier.token';

  var ROLE_LABEL = {
    ADMIN: '店长',
    STORE_MANAGER: '店长',
    CASHIER: '收银员',
    THERAPIST: '技师'
  };

  function get(key) {
    try { return sessionStorage.getItem(key) || ''; } catch (e) { return ''; }
  }

  function initialOf(name) {
    var s = String(name || '').trim();
    return s ? s.slice(0, 1) : '·';
  }

  /* 兼容旧页面：它们还在调 syncFoot()，实际渲染的是右上角账号 */
  function syncFoot() {
    syncAccount();
  }

  /* ===================== 右上角账号 ===================== */

  var AVATAR_CACHE = { key: '', url: '' };

  function accountHtml() {
    return '' +
      '<div class="account" id="account">' +
      '  <button type="button" class="account-btn" id="accountBtn"' +
      '          aria-haspopup="menu" aria-expanded="false" aria-label="账号菜单">' +
      '    <span class="avatar" id="accountAvatar"><span class="avatar-initial">·</span></span>' +
      '    <span class="account-name" id="accountName">未登录</span>' +
      '    <svg class="account-caret" aria-hidden="true"><use href="/icons.svg#i-chevron"/></svg>' +
      '  </button>' +
      '  <div class="account-menu" id="accountMenu" role="menu" hidden>' +
      '    <div class="account-head">' +
      '      <span class="avatar avatar-lg" id="menuAvatar"><span class="avatar-initial">·</span></span>' +
      '      <div class="account-head-text">' +
      '        <strong id="menuName">未登录</strong>' +
      '        <span id="menuRole">—</span>' +
      '      </div>' +
      '    </div>' +
      '    <button type="button" class="account-item" role="menuitem" id="avatarPick">' +
      '      <svg aria-hidden="true"><use href="/icons.svg#i-camera"/></svg><span>更换头像</span>' +
      '    </button>' +
      '    <button type="button" class="account-item" role="menuitem" id="switchAccount">' +
      '      <svg aria-hidden="true"><use href="/icons.svg#i-switch"/></svg><span>切换账号</span>' +
      '    </button>' +
      '    <button type="button" class="account-item danger" role="menuitem" id="logoutItem">' +
      '      <svg aria-hidden="true"><use href="/icons.svg#i-logout"/></svg><span>退出登录</span>' +
      '    </button>' +
      '  </div>' +
      '</div>' +
      '<input type="file" id="avatarInput" accept="image/png,image/jpeg,image/webp" hidden>';
  }

  /* 头像图带 JWT 取，页面里没有 <img src> 直连的余地：
     头像挂在公开路径上，谁拿到链接都能按员工 id 猜。 */
  function loadAvatar(version) {
    var token = get(TOKEN_KEY);
    if (!token) return;
    var key = version || 'default';
    if (AVATAR_CACHE.key === key && AVATAR_CACHE.url) {
      paintAvatar(AVATAR_CACHE.url);
      return;
    }
    fetch('/admin/profile/avatar', { headers: { Authorization: 'Bearer ' + token } })
      .then(function (res) {
        if (!res.ok) return null;
        return res.blob();
      })
      .then(function (blob) {
        if (!blob) return;
        if (AVATAR_CACHE.url) URL.revokeObjectURL(AVATAR_CACHE.url);
        AVATAR_CACHE = { key: key, url: URL.createObjectURL(blob) };
        paintAvatar(AVATAR_CACHE.url);
      })
      .catch(function () { /* 取不到就用姓名首字，不该因为头像挂掉 */ });
  }

  function paintAvatar(url) {
    ['accountAvatar', 'menuAvatar'].forEach(function (id) {
      var box = document.getElementById(id);
      if (!box) return;
      var img = box.querySelector('img');
      if (!img) {
        img = document.createElement('img');
        img.alt = '';
        box.appendChild(img);
      }
      img.src = url;
      box.classList.add('has-img');
    });
  }

  function syncAccount() {
    var name = get(NAME_KEY);
    var roleLabel = ROLE_LABEL[get(ROLE_KEY)] || '';
    var shown = name || '未登录';
    var initial = initialOf(name);

    var nameEl = document.getElementById('accountName');
    if (nameEl) nameEl.textContent = shown;
    var menuName = document.getElementById('menuName');
    if (menuName) menuName.textContent = shown;
    var menuRole = document.getElementById('menuRole');
    if (menuRole) {
      menuRole.textContent = name
        ? (roleLabel && name !== roleLabel ? roleLabel + ' · 已登录' : '已登录')
        : '请先登录';
    }
    ['accountAvatar', 'menuAvatar'].forEach(function (id) {
      var box = document.getElementById(id);
      if (!box) return;
      var ini = box.querySelector('.avatar-initial');
      if (ini) ini.textContent = initial;
      if (box.classList.contains('has-img')) return;
    });

    if (name) {
      var version = '';
      try { version = sessionStorage.getItem('moxi.cashier.avatar') || ''; } catch (e) { version = ''; }
      loadAvatar(version);
    }
  }

  function openMenu(open) {
    var menu = document.getElementById('accountMenu');
    var btn = document.getElementById('accountBtn');
    if (!menu) return;
    menu.hidden = !open;
    if (btn) btn.setAttribute('aria-expanded', open ? 'true' : 'false');
    if (open) {
      var first = menu.querySelector('.account-item');
      if (first) first.focus();
    }
  }

  function toastSafe(msg) {
    if (typeof window.toast === 'function') { window.toast(msg); return; }
    console.log(msg);
  }

  /* 退出/切换账号都走这里：清掉会话再整页重载，页面自己的登录框逻辑就会接管。
     不去调各页的 logout()——老页面各自复制了一份，签名还不一样，
     统一从这里走才不会漏掉某个 key。 */
  function signOut(message) {
    ['moxi.cashier.token', 'moxi.cashier.name', 'moxi.cashier.role',
      'moxi.cashier.avatar', 'moxi.cashier.store', 'moxi.tabs'].forEach(function (k) {
      try { sessionStorage.removeItem(k); } catch (e) { /* 忽略 */ }
    });
    try { sessionStorage.setItem('moxi.flash', message); } catch (e) { /* 忽略 */ }
    location.reload();
  }

  /* 重载前留的话，在这里补一句，用户才知道是自己点出来的 */
  function flushFlash() {
    var msg = '';
    try {
      msg = sessionStorage.getItem('moxi.flash') || '';
      if (msg) sessionStorage.removeItem('moxi.flash');
    } catch (e) { return; }
    if (msg) toastSafe(msg);
  }

  function uploadAvatar(file) {
    var token = get(TOKEN_KEY);
    if (!token) return;
    if (file.size > 4 * 1024 * 1024) {
      toastSafe('图片不能超过 4MB');
      return;
    }
    var form = new FormData();
    form.append('file', file);
    fetch('/admin/profile/avatar', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + token },
      body: form
    })
      .then(function (res) {
        if (res.status === 401) {
          toastSafe('登录已过期，请重新登录');
          return null;
        }
        return res.json();
      })
      .then(function (body) {
        if (!body) return;
        if (body.code !== 0) {
          toastSafe(body.message || '头像上传失败');
          return;
        }
        var version = (body.data && body.data.avatarVersion) || String(Date.now());
        try { sessionStorage.setItem('moxi.cashier.avatar', version); } catch (e) { /* 忽略 */ }
        AVATAR_CACHE = { key: '', url: '' };
        loadAvatar(version);
        toastSafe('头像已更新');
      })
      .catch(function () { toastSafe('网络不通，头像没传上去'); });
  }

  function initAccount() {
    var right = document.getElementById('pagebarRight');
    if (!right) return;
    right.innerHTML = accountHtml();

    var btn = document.getElementById('accountBtn');
    var menu = document.getElementById('accountMenu');
    if (btn) {
      btn.addEventListener('click', function (e) {
        e.stopPropagation();
        openMenu(menu.hidden);
      });
    }
    document.addEventListener('click', function (e) {
      if (!menu || menu.hidden) return;
      if (menu.contains(e.target) || (btn && btn.contains(e.target))) return;
      openMenu(false);
    });
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && menu && !menu.hidden) openMenu(false);
    });

    var pick = document.getElementById('avatarPick');
    var input = document.getElementById('avatarInput');
    if (pick && input) {
      pick.addEventListener('click', function () {
        openMenu(false);
        input.value = '';
        input.click();
      });
      input.addEventListener('change', function () {
        var file = input.files && input.files[0];
        if (file) uploadAvatar(file);
      });
    }

    var swap = document.getElementById('switchAccount');
    if (swap) {
      swap.addEventListener('click', function () {
        openMenu(false);
        signOut('已退出，请用其他账号登录');
      });
    }
    var out = document.getElementById('logoutItem');
    if (out) {
      out.addEventListener('click', function () {
        openMenu(false);
        signOut('已退出登录');
      });
    }
    syncAccount();
  }

  /* ===================== 顶部标签 ===================== */

  /* 左侧导航点一次就整页重载，来回对比两页只能靠浏览器后退。
     这里把开过的页面记在 sessionStorage 里，页头排成一排可以点着换。 */
  var TAB_KEY = 'moxi.tabs';
  var HOME = '/index.html';

  function readTabs() {
    try {
      var raw = sessionStorage.getItem(TAB_KEY);
      var list = raw ? JSON.parse(raw) : [];
      return Array.isArray(list) ? list : [];
    } catch (e) { return []; }
  }

  function writeTabs(list) {
    try { sessionStorage.setItem(TAB_KEY, JSON.stringify(list)); } catch (e) { /* 忽略 */ }
  }

  function here() {
    var p = location.pathname;
    return (!p || p === '/') ? HOME : p;
  }

  /* 标签文字直接取页面自己的标题，省得再维护一张「路径→名称」表 */
  function pageTitle() {
    var h1 = document.querySelector('.pagebar h1');
    var t = h1 ? h1.textContent.trim() : '';
    return t || '页面';
  }

  function tabAllowed(href) {
    return !window.MOXI_ROLE || MOXI_ROLE.pageAllowed(href);
  }

  /* 进页面就把自己记上：从别处跳进来的页面同样会出现在标签里 */
  function rememberCurrent() {
    var now = here();
    var list = readTabs().filter(function (t) { return t && t.href; });
    var found = false;
    list.forEach(function (t) {
      if (t.href === now) { t.title = pageTitle(); found = true; }
    });
    if (!found) list.push({ href: now, title: pageTitle() });
    /* 概览固定第一位，且不给关闭按钮：标签关光了总得有个落脚处 */
    var homeTitle = '概览';
    list.forEach(function (t) { if (t.href === HOME && t.title) homeTitle = t.title; });
    list = list.filter(function (t) { return t.href !== HOME; });
    list.unshift({ href: HOME, title: homeTitle });
    writeTabs(list);
    return list;
  }

  function closeTab(href) {
    var list = readTabs();
    var idx = -1;
    list.forEach(function (t, i) { if (t.href === href) idx = i; });
    if (idx < 0) return;
    /* 关掉当前页就退回左边那一页；没有左边就回概览 */
    var left = list[idx - 1] ? list[idx - 1].href : HOME;
    list.splice(idx, 1);
    writeTabs(list);
    /* 走 MOXI_NAV 才有跳页进度条；没有它（理论上不会）就退回裸跳转 */
    if (href === here()) {
      if (window.MOXI_NAV) MOXI_NAV.go(left); else location.href = left;
      return;
    }
    renderTabs();
  }

  function renderTabs() {
    var strip = document.getElementById('tabStrip');
    if (!strip) return;
    var now = here();
    /* 换账号登录后，上一位留下的、当前角色进不去的标签要跟着消失 */
    var list = rememberCurrent().filter(function (t) { return tabAllowed(t.href); });

    strip.innerHTML = '';
    list.forEach(function (t) {
      var tab = document.createElement('span');
      tab.className = 'tab' + (t.href === now ? ' on' : '');

      var label = document.createElement('a');
      label.className = 'tab-label';
      label.href = t.href;
      label.textContent = t.title || t.href;
      if (t.href === now) label.setAttribute('aria-current', 'page');
      tab.appendChild(label);

      if (t.href !== HOME) {
        var x = document.createElement('button');
        x.type = 'button';
        x.className = 'tab-close';
        x.setAttribute('aria-label', '关闭「' + (t.title || '') + '」');
        x.textContent = '×';
        x.addEventListener('click', function (ev) {
          ev.preventDefault();
          ev.stopPropagation();
          closeTab(t.href);
        });
        tab.appendChild(x);
      }
      strip.appendChild(tab);
    });

    /* 标签开多了会横向溢出，当前那个得自己滚进来，否则点开看不见 */
    var on = strip.querySelector('.tab.on');
    if (on && on.scrollIntoView) on.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    syncTabEdges();
  }

  function initTabs() {
    var bar = document.querySelector('.pagebar');
    if (!bar) return;
    var strip = document.createElement('nav');
    strip.className = 'tabstrip';
    strip.id = 'tabStrip';
    strip.setAttribute('aria-label', '已打开的页面');
    var right = document.getElementById('pagebarRight');
    if (right) bar.insertBefore(strip, right); else bar.appendChild(strip);
    renderTabs();
  }

  /* 标签超出宽度时，把被切的那一侧做成渐隐边，明摆着告诉人后面还有。
     滚动条是藏掉的（页头里放一条横条会把文字挤歪），没有这个提示，
     右边的标签就是硬切一刀，看着像排版坏了。 */
  function syncTabEdges() {
    var strip = document.getElementById('tabStrip');
    if (!strip) return;
    var max = strip.scrollWidth - strip.clientWidth;
    strip.classList.toggle('can-l', strip.scrollLeft > 1);
    strip.classList.toggle('can-r', max > 1 && strip.scrollLeft < max - 1);
  }

  function initTabEdges() {
    var strip = document.getElementById('tabStrip');
    if (!strip) return;
    strip.addEventListener('scroll', syncTabEdges, { passive: true });
    window.addEventListener('resize', syncTabEdges);
    /* 竖滚轮在标签条上改成横滚：一排标签配一条横滚动条太占地方，
       但鼠标只有竖轮，不给这个映射就只能靠拖。 */
    strip.addEventListener('wheel', function (e) {
      if (e.deltaY === 0 || strip.scrollWidth <= strip.clientWidth) return;
      if (Math.abs(e.deltaX) > Math.abs(e.deltaY)) return;
      strip.scrollLeft += e.deltaY;
      e.preventDefault();
    }, { passive: false });
    syncTabEdges();
  }

  /* ===================== 窄屏抽屉 ===================== */

  function openDrawer(open) {
    var bar = document.getElementById('sidebar');
    var mask = document.getElementById('sidebarMask');
    var btn = document.getElementById('menuBtn');
    if (!bar) return;
    bar.classList.toggle('open', open);
    if (mask) mask.classList.toggle('show', open);
    if (btn) btn.setAttribute('aria-expanded', open ? 'true' : 'false');
  }

  function init() {
    var btn = document.getElementById('menuBtn');
    var mask = document.getElementById('sidebarMask');
    if (btn) {
      btn.addEventListener('click', function () {
        openDrawer(!document.getElementById('sidebar').classList.contains('open'));
      });
    }
    if (mask) mask.addEventListener('click', function () { openDrawer(false); });
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') openDrawer(false);
    });
    /* 窄屏点了导航项就关抽屉，否则新页面加载前还盖着一层 */
    var nav = document.getElementById('sidebar');
    if (nav) {
      nav.addEventListener('click', function (e) {
        if (e.target.closest && e.target.closest('a[href]')) openDrawer(false);
      });
    }
    syncFoot();
    initAccount();
    initTabs();
    initTabEdges();
    flushFlash();
  }

  window.MOXI_SHELL = {
    syncFoot: syncFoot,
    syncAccount: syncAccount,
    openDrawer: openDrawer
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
