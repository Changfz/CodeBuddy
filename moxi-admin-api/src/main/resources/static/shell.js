/* 外壳交互：左侧导航在窄屏变成抽屉，侧栏底部显示当前登录人。
   页面只负责渲染自己的内容，这几件事不该各页抄一遍。 */
(function () {
  'use strict';

  var NAME_KEY = 'moxi.cashier.name';
  var ROLE_KEY = 'moxi.cashier.role';

  var ROLE_LABEL = {
    ADMIN: '店长',
    STORE_MANAGER: '店长',
    CASHIER: '收银员',
    THERAPIST: '技师'
  };

  function get(key) {
    try { return sessionStorage.getItem(key) || ''; } catch (e) { return ''; }
  }

  /* 侧栏底部：没登录时显示占位，登录后由 syncFoot 覆盖 */
  function syncFoot() {
    var user = document.getElementById('footUser');
    var role = document.getElementById('footRole');
    if (!user) return;
    var name = get(NAME_KEY);
    var roleLabel = ROLE_LABEL[get(ROLE_KEY)] || '';
    user.textContent = name || '未登录';
    if (role) {
      /* 店长账号的姓名常常就叫「店长」，两行一样会像出错，这时说状态 */
      role.textContent = (!name || name === roleLabel) ? (name ? '已登录' : '—') : roleLabel;
    }
  }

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
  }

  window.MOXI_SHELL = { syncFoot: syncFoot, openDrawer: openDrawer };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
