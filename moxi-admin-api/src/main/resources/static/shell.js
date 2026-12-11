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
      'moxi.cashier.avatar', 'moxi.cashier.store'].forEach(function (k) {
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
