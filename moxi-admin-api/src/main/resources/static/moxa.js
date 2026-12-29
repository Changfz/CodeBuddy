/* 艾灸养生 · 新管理端公共脚本：导航外壳、请求、格式化、弹层、提示。
   依赖 /role-guard.js（登录跳转与权限缓存）和 /moxa-icons.js（icon()）。 */
(() => {
  'use strict';

  const TOKEN_KEY = 'moxi.cashier.token';
  const NAME_KEY = 'moxi.cashier.name';
  const ROLE_KEY = 'moxi.cashier.role';

  const $ = (sel, root) => (root || document).querySelector(sel);
  const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));

  const esc = (s) => String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;');

  const num = (v) => Number(v || 0);

  const fmt = (value, decimals = 0) => {
    const n = Number(value || 0);
    return n.toLocaleString('en-US', { minimumFractionDigits: decimals, maximumFractionDigits: decimals });
  };

  const plainMoney = (v) => fmt(v, 2);
  const money = (v) => '¥' + plainMoney(v);
  const qty = (v) => { const n = num(v); return Number.isInteger(n) ? String(n) : String(Number(n.toFixed(3))); };

  const currency = (value) => {
    const n = num(value);
    const sign = n < 0 ? '-' : '';
    const abs = Math.abs(n);
    const parts = abs.toFixed(2).split('.');
    return sign + '<small>¥</small>' + fmt(Number(parts[0])) + '<small class="cents">.' + parts[1] + '</small>';
  };

  const dateOnly = (s) => { if (!s) return '—'; return String(s).slice(0, 10); };
  const dateTimeStr = (s) => { if (!s) return '—'; return String(s).replace('T', ' ').slice(0, 16); };

  const isoAt = (diff) => {
    const d = new Date(); d.setDate(d.getDate() - diff);
    const p = (n) => String(n).padStart(2, '0');
    return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
  };

  const dateAt = (diff, mode = 'full') => {
    const d = new Date(); d.setDate(d.getDate() - diff);
    const m = ('0' + (d.getMonth() + 1)).slice(-2), day = ('0' + d.getDate()).slice(-2);
    if (mode === 'axis') return m + '/' + day;
    if (mode === 'short') return d.getFullYear() + '-' + m + '-' + day;
    return d.getFullYear() + '年' + (+m) + '月' + (+day) + '日　星期' + '日一二三四五六'[d.getDay()];
  };

  const maskPhone = (p) => {
    const s = String(p || '');
    if (!s) return '散客';
    return s.length >= 7 ? s.slice(0, 3) + '****' + s.slice(-4) : s;
  };

  const shortId = (id) => {
    const s = String(id == null ? '' : id);
    return s.length > 6 ? '…' + s.slice(-6) : s;
  };

  const discountText = (rate) => {
    const r = num(rate);
    if (r <= 0 || r >= 1) return '不打折';
    return (Math.round(r * 100) / 10) + ' 折';
  };

  const debounce = (fn, ms) => {
    let timer = null;
    return function (...args) {
      clearTimeout(timer);
      timer = setTimeout(() => fn.apply(this, args), ms);
    };
  };

  /* ---------- 会话 / 请求 ---------- */
  const token = () => { try { return sessionStorage.getItem(TOKEN_KEY) || ''; } catch (e) { return ''; } };

  const logout = () => {
    try {
      sessionStorage.removeItem(TOKEN_KEY);
      sessionStorage.removeItem(NAME_KEY);
      sessionStorage.removeItem(ROLE_KEY);
    } catch (e) {}
    if (window.MOXI_ROLE) {
      MOXI_ROLE.clearPermissions();
      MOXI_ROLE.markAuthed();
    }
    location.replace('/login.html');
  };

  const BIG_INT = /([:\[,]\s*)(-?\d{16,})(?=\s*[,}\]])/g;

  async function api(path, opts) {
    const o = Object.assign({ headers: {} }, opts || {});
    o.headers = Object.assign({ 'Content-Type': 'application/json' }, o.headers || {});
    const t = token();
    if (t) o.headers['Authorization'] = 'Bearer ' + t;
    let res;
    try { res = await fetch(path, o); }
    catch (e) { throw new Error('网络不通，请检查服务是否在运行'); }
    if (res.status === 401) { logout(); throw new Error('登录已过期，请重新登录'); }
    if (res.status === 403) { throw new Error('当前账号没有这个权限，需要店长操作'); }
    const text = await res.text();
    let body = null;
    try { body = text ? JSON.parse(text.replace(BIG_INT, '$1"$2"')) : null; } catch (e) {}
    if (!body) {
      if (!res.ok) throw new Error('服务返回 ' + res.status);
      return null;
    }
    if (typeof body.code === 'number' && body.code !== 0) {
      throw new Error(body.message || ('请求失败 code=' + body.code));
    }
    return body.data;
  }

  /* ---------- 提示 / 弹层 ---------- */
  let toastTimer = null;
  function toast(msg) {
    const t = $('#toast'); if (!t) return;
    t.textContent = String(msg == null ? '' : msg);
    t.classList.add('visible');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.classList.remove('visible'), 2800);
  }

  const dialog = () => $('#modal');

  function showModal(title, content, drawer) {
    const d = dialog(); if (!d) return null;
    d.className = drawer ? 'drawer' : '';
    d.innerHTML = '<div class="dialog-head"><h2 id="modalTitle">' + esc(title) + '</h2>'
      + '<button class="icon-button" data-action="close" aria-label="关闭" title="关闭">' + icon('close') + '</button></div>'
      + '<div class="dialog-inner">' + content + '</div>';
    if (!d.open) d.showModal();
    d.scrollTop = 0;
    return d;
  }

  function closeModal() { const d = dialog(); if (d && d.open) d.close(); }

  /* ---------- 片段 ---------- */
  const iconBtn = (name, action, title) =>
    '<button class="icon-button" data-action="' + action + '" aria-label="' + esc(title) + '" title="' + esc(title) + '">' + icon(name) + '</button>';

  const actionBtn = (act, label, ico, clazz = 'btn') =>
    '<button class="' + clazz + '" data-action="' + act + '">' + (ico ? icon(ico) : '') + esc(label) + '</button>';

  const linkMore = (a, title = '查看全部') =>
    '<button class="more" data-action="' + a + '">' + esc(title) + icon('right') + '</button>';

  const summary = (items, extra = '') =>
    '<div class="summary ' + extra + '">' + items.map(([label, value, sub, ico]) =>
      '<div class="stat"><div class="stat-label">' + (ico ? icon(ico) : '') + esc(label) + '</div>'
      + '<div class="number">' + value + '</div><div class="stat-extra">' + (sub || '') + '</div></div>'
    ).join('') + '</div>';

  const pageHeader = (title, tools, desc = '') =>
    '<div class="page-head"><h1>' + esc(title) + '</h1>' + desc + '<div class="tools">' + tools + '</div></div>';

  /* ---------- 导航 ---------- */
  const NAV_GROUPS = [
    ['门店', [
      ['dashboard', '今日概览', '/index.html'],
      ['cashier', '收银台', '/cashier.html'],
      ['orders', '订单管理', '/orders.html'],
      ['calendar', '预约管理', '/appointments.html'],
      ['schedule', '员工排班', '/schedule.html'],
      ['message', '消息中心', '/notices.html'],
    ]],
    ['客户', [
      ['users', '会员管理', '/members.html'],
      ['card', '会员充值', '/recharge.html'],
      ['leaf', '项目管理', '/catalog.html'],
      ['box', '库存管理', '/inventory.html'],
    ]],
    ['经营', [
      ['report', '经营报表', '/report.html'],
      ['coin', '提成管理', '/commission.html'],
    ]],
  ];
  const SYSTEM_LINKS = [
    ['充值规则', '/recharge-rules.html'],
    ['会员等级', '/member-levels.html'],
    ['员工账号', '/staff.html'],
    ['门店资料', '/store.html'],
    ['权限维护', '/permissions.html'],
  ];

  const ROLE_LABEL = { ADMIN: '店长', STORE_MANAGER: '店长', CASHIER: '收银员', THERAPIST: '技师' };
  const roleLabel = (code) => ROLE_LABEL[code] || code || '店长';

  let noticeStats = null;

  function normalizePath(path) {
    return path === '/' || !path ? '/index.html' : path;
  }

  function renderNav(active) {
    const nav = $('#navigation'); if (!nav) return;
    const cur = normalizePath(active || location.pathname);
    const allowed = (href) => !window.MOXI_ROLE || MOXI_ROLE.pageAllowed(href);

    const groupsHtml = NAV_GROUPS.map(([group, items]) => {
      const links = items.map(([ico, text, href]) => {
        if (!allowed(href)) return '';
        const extra = href === '/notices.html' ? '<b class="bubble" id="noticeBubble" hidden></b>' : '';
        const current = href === cur ? ' aria-current="page"' : '';
        return '<a href="' + href + '"' + current + '>' + icon(ico) + '<span>' + esc(text) + '</span>' + extra + '</a>';
      }).join('');
      return '<div class="nav-group"><div class="nav-label">' + esc(group) + '</div>' + links + '</div>';
    }).join('');

    const subLinks = SYSTEM_LINKS.map(([text, href]) => {
      if (!allowed(href)) return '';
      const current = href === cur ? ' aria-current="page"' : '';
      return '<a href="' + href + '"' + current + '>' + esc(text) + '</a>';
    }).join('');

    nav.innerHTML = groupsHtml + '<div class="nav-group system">'
      + '<button data-action="settings" aria-expanded="false">' + icon('gear') + '<span>系统设置</span>' + icon('down') + '</button>'
      + '<div class="subnav" hidden>' + subLinks + '</div></div>';

    nav.querySelectorAll('.nav-group').forEach((g) => {
      g.hidden = !g.querySelector('a[href]');
    });
    renderNoticeBubble();
    syncNavTitles();
  }

  // 窄栏/折叠时文字隐藏，靠 title 提示；展开时去掉原生 title 气泡避免遮挡
  function syncNavTitles() {
    const compact = document.body.classList.contains('narrow') || document.body.classList.contains('collapsed');
    $$('#navigation a, #navigation button[data-action="settings"]').forEach((el) => {
      const span = el.querySelector('span');
      if (!span) return;
      if (compact) el.setAttribute('title', span.textContent);
      else el.removeAttribute('title');
    });
  }

  function renderNoticeBubble() {
    const bubble = $('#noticeBubble'); if (!bubble) return;
    const pending = noticeStats ? num(noticeStats.pending) : 0;
    bubble.hidden = pending <= 0;
    bubble.textContent = pending > 99 ? '99+' : String(pending);
  }

  async function loadNoticeStats() {
    try {
      noticeStats = await api('/admin/notices/stats');
      renderNoticeBubble();
      return noticeStats;
    } catch (e) { return null; }
  }

  /* ---------- 外壳交互 ---------- */
  let shellBound = false;

  function closePopover() {
    const p = $('#popover'); if (!p) return;
    p.hidden = true;
    const u = $('.user'); if (u) u.setAttribute('aria-expanded', 'false');
  }

  function togglePopover(kind) {
    const p = $('#popover'); if (!p) return;
    const u = $('.user');
    if (!p.hidden && p.dataset.kind === kind) { closePopover(); return; }
    p.dataset.kind = kind;
    if (kind === 'account') {
      let name = '店长', roleCode = 'ADMIN';
      try {
        name = sessionStorage.getItem(NAME_KEY) || '店长';
        roleCode = sessionStorage.getItem(ROLE_KEY) || 'ADMIN';
      } catch (e) {}
      p.innerHTML = '<b>' + esc(name) + '</b><p>' + esc(roleLabel(roleCode)) + ' · 艾灸养生店</p>'
        + '<button data-action="logout">' + icon('left') + '退出登录</button>';
    } else {
      const pending = noticeStats ? num(noticeStats.pending) : 0;
      p.innerHTML = '<b>待办提醒</b>'
        + '<a href="/notices.html">' + icon('message') + '待发消息 <strong>' + pending + ' 条</strong></a>'
        + '<a href="/inventory.html">' + icon('box') + '库存管理</a>';
    }
    p.hidden = false;
    if (u) u.setAttribute('aria-expanded', String(kind === 'account'));
  }

  const narrow = () => window.matchMedia('(max-width: 980px)').matches;

  function toggleMenu() {
    const btn = $('#menu');
    if (narrow()) {
      const open = document.body.classList.toggle('menu-open');
      if (btn) btn.setAttribute('aria-expanded', String(open));
    } else {
      const collapsed = document.body.classList.toggle('collapsed');
      if (btn) btn.setAttribute('aria-expanded', String(!collapsed));
      syncNavTitles();
    }
  }

  function closeMenu() {
    document.body.classList.remove('menu-open');
    const btn = $('#menu');
    if (btn) btn.setAttribute('aria-expanded', String(!narrow() && !document.body.classList.contains('collapsed')));
  }

  function bindShell() {
    if (shellBound) return;
    shellBound = true;

    document.addEventListener('click', (e) => {
      const actionEl = e.target.closest('[data-action]');
      const action = actionEl ? actionEl.dataset.action : null;

      if (action === 'menu') { toggleMenu(); return; }
      if (action === 'settings') {
        document.body.classList.remove('collapsed');
        const panel = $('.subnav');
        if (panel) {
          panel.hidden = !panel.hidden;
          actionEl.setAttribute('aria-expanded', String(!panel.hidden));
          if (!panel.hidden) panel.scrollIntoView({ block: 'nearest' });
        }
        return;
      }
      if (action === 'account') { togglePopover('account'); return; }
      if (action === 'notifications') { togglePopover('notifications'); return; }
      if (action === 'logout') { logout(); return; }
      if (action === 'close') { closeModal(); return; }

      if (!e.target.closest('.user,.bell')) closePopover();
      if (e.target.closest('a[href]')) closeMenu();

      const d = dialog();
      if (d && d.open && e.target === d) {
        const r = d.getBoundingClientRect();
        if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) d.close();
      }
    });

    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') { closePopover(); closeMenu(); }
    });

    const d = dialog();
    if (d) d.addEventListener('close', () => { d.innerHTML = ''; });

    const menu = $('#menu');
    if (menu) menu.setAttribute('aria-expanded', String(!narrow() && !document.body.classList.contains('collapsed')));

    window.addEventListener('resize', () => { if (!narrow()) document.body.classList.remove('menu-open'); });
  }

  async function loadProfile() {
    try {
      const me = await api('/admin/profile/me');
      if (me) {
        if (me.realName) {
          try { sessionStorage.setItem(NAME_KEY, me.realName); } catch (e) {}
          const el = $('#userName'); if (el) el.textContent = me.realName;
        }
        if (me.roleCode) {
          try { sessionStorage.setItem(ROLE_KEY, me.roleCode); } catch (e) {}
        }
      }
      return me;
    } catch (e) { return null; }
  }

  function initShell(opts) {
    opts = opts || {};
    const active = normalizePath(opts.active || location.pathname);
    bindShell();
    renderNav(active);

    // 静态图标：<span data-icon="...">
    $$('[data-icon]').forEach((el) => {
      if (el.querySelector('svg')) return;
      el.insertAdjacentHTML('afterbegin', icon(el.dataset.icon));
    });

    // 手机底部导航高亮
    $$('.mobile-tabs a').forEach((a) => {
      if (normalizePath(a.getAttribute('href')) === active) a.setAttribute('aria-current', 'page');
      else a.removeAttribute('aria-current');
    });

    // 顶部用户名先用缓存
    try {
      const cachedName = sessionStorage.getItem(NAME_KEY);
      if (cachedName) { const el = $('#userName'); if (el) el.textContent = cachedName; }
    } catch (e) {}

    if (window.MOXI_ROLE && !MOXI_ROLE.guardPage()) return Promise.resolve(null);

    const profileP = loadProfile();
    const permsP = window.MOXI_ROLE ? MOXI_ROLE.refreshPermissions().then(() => {
      renderNav(active);
      if (!MOXI_ROLE.guardPage()) return null;
      return true;
    }).catch(() => null) : Promise.resolve(null);

    const noticeP = loadNoticeStats();

    return Promise.all([profileP, permsP, noticeP]);
  }

  window.MOXA = {
    $, $$, esc, num, fmt, plainMoney, money, qty, currency,
    dateOnly, dateTimeStr, isoAt, dateAt, maskPhone, shortId, discountText, debounce,
    token, logout, api, toast, showModal, closeModal,
    iconBtn, actionBtn, linkMore, summary, pageHeader,
    initShell, renderNav,
    syncNavTitles,
  };
})();
