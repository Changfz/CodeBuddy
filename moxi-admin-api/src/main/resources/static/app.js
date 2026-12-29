/* 后台页面公共脚本：登录门、请求封装、格式化、抽屉、toast。
   五个页面各自复制过一份，改一处要改五遍，所以收到这里。 */

const $ = (id) => document.getElementById(id);
const TOKEN_KEY = 'moxi.cashier.token';
const NAME_KEY = 'moxi.cashier.name';
const ROLE_KEY = 'moxi.cashier.role';
const STORE_ID = 1;

/* ===================== 提示 ===================== */
function humanize(msg) {
  const plain = String(msg || '').replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim();
  return plain.length > 96 ? plain.slice(0, 96) + '…' : plain;
}

let toastTimer = null;
function toast(msg, isErr) {
  const t = $('toast');
  if (!t) return;
  t.textContent = humanize(msg);
  t.className = 'toast show' + (isErr ? ' err' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.className = 'toast'; }, isErr ? 5200 : 2600);
}

function esc(s) {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

/* ===================== 会话 ===================== */
function token() { return sessionStorage.getItem(TOKEN_KEY) || ''; }

function logout(silent) {
  sessionStorage.removeItem(TOKEN_KEY);
  sessionStorage.removeItem(NAME_KEY);
  sessionStorage.removeItem(ROLE_KEY);
  // 权限缓存也得清：不清的话换账号登录会沿用上一位的菜单，
  // 看着像「新账号有了不该有的权限」
  if (window.MOXI_ROLE) MOXI_ROLE.clearPermissions();
  // 登录框要重新出现：<html> 上的 authed 不摘掉，CSS 会一直把它藏着
  if (window.MOXI_ROLE) MOXI_ROLE.markAuthed();
  if (!silent) toast('已退出');
  $('app').hidden = true;
  location.replace('/login.html');
  if (window.MOXI_SHELL) MOXI_SHELL.syncFoot();
  if (window.MOXI_SHELL) MOXI_SHELL.syncAccount();
  const u = $('username');
  if (u) u.focus();
}

/* 页面自己的脚本里也有叫 logout 的，统一挂到 window 上让外壳调用 */
window.logout = logout;

/* ===================== 请求 ===================== */
/* 19 位雪花 ID 超出安全整数，parse 前转字符串，否则 id 会静默改值 */
const BIG_INT = /([:\[,]\s*)(-?\d{16,})(?=\s*[,}\]])/g;

async function api(path, opts) {
  const o = Object.assign({ headers: {} }, opts || {});
  o.headers = Object.assign({ 'Content-Type': 'application/json' }, o.headers || {});
  const t = token();
  if (t) o.headers['Authorization'] = 'Bearer ' + t;

  let res;
  try {
    res = await fetch(path, o);
  } catch (e) {
    throw new Error('网络不通，请检查服务是否在运行');
  }
  // 401 是真的掉线，403 只是这一下没权限：混在一起处理会把技师点错按钮
  // 当成登录过期，直接踢回登录页。
  if (res.status === 401) {
    logout(true);
    throw new Error('登录已过期，请重新登录');
  }
  if (res.status === 403) {
    throw new Error('当前账号没有这个权限，需要店长操作');
  }
  const text = await res.text();
  let body = null;
  try {
    body = text ? JSON.parse(text.replace(BIG_INT, '$1"$2"')) : null;
  } catch (e) { /* 非 JSON，例如 404 页面 */ }
  if (!body) {
    if (!res.ok) throw new Error('服务返回 ' + res.status);
    return null;
  }
  if (typeof body.code === 'number' && body.code !== 0) {
    throw new Error(body.message || ('请求失败 code=' + body.code));
  }
  return body.data;
}

/* ===================== 格式化 ===================== */
const pad = (n) => String(n).padStart(2, '0');
const iso = (d) => d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
const md = (s) => String(s).slice(5).replace('-', '/');

const num = (v) => Number(v || 0);
const money = (v) => '¥' + num(v).toLocaleString('zh-CN',
  { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const plainMoney = (v) => num(v).toLocaleString('zh-CN',
  { minimumFractionDigits: 2, maximumFractionDigits: 2 });

/* 数量可能是小数（0.5 支艾条），去掉多余的零 */
function qty(v) {
  const n = num(v);
  return Number.isInteger(n) ? String(n) : String(Number(n.toFixed(3)));
}

function dateTime(s) {
  if (!s) return '—';
  return String(s).replace('T', ' ').slice(0, 16);
}

function dateOnly(s) {
  if (!s) return '—';
  return String(s).slice(0, 10);
}

/* 整元不显示小数：规则卡上「1,000.00」看着累，写成「1,000」 */
function amt(v) {
  const n = num(v);
  return Number.isInteger(n) ? n.toLocaleString('zh-CN') : plainMoney(n);
}

/* ===================== 抽屉 ===================== */
function openDrawer(title, bodyHtml) {
  const d = $('drawer');
  if (!d) return;
  $('drawerTitle').textContent = title;
  $('drawerBody').innerHTML = bodyHtml;
  d.classList.add('open');
  $('drawerMask').classList.add('open');
  $('drawerBody').scrollTop = 0;
}

function closeDrawer() {
  const d = $('drawer');
  if (!d) return;
  d.classList.remove('open');
  $('drawerMask').classList.remove('open');
}

/* ===================== 登录门 ===================== */
async function bootPage(onReady) {
  const form = $('loginForm');
  if (form) {
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const btn = $('loginBtn');
      const err = $('loginErr');
      err.textContent = '';
      btn.disabled = true;
      btn.textContent = '登录中…';
      try {
        const data = await api('/admin/auth/login', {
          method: 'POST',
          body: JSON.stringify({
            username: $('username').value.trim(),
            password: $('password').value
          })
        });
        sessionStorage.setItem(TOKEN_KEY, data.token);
        sessionStorage.setItem(NAME_KEY, data.realName || data.username || 'admin');
        sessionStorage.setItem(ROLE_KEY, data.roleCode || 'ADMIN');
        enterApp();
        onReady();
      } catch (ex) {
        err.textContent = humanize(ex.message);
      } finally {
        btn.disabled = false;
        btn.textContent = '登录';
      }
    });
  }

  const mask = $('drawerMask');
  if (mask) mask.addEventListener('click', closeDrawer);
  const close = $('drawerClose');
  if (close) close.addEventListener('click', closeDrawer);
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') closeDrawer();
  });

  if (token()) {
    // 角色可能在两次访问之间被店长改过：拿服务端的现值覆盖本地缓存，
    // 免得菜单还按旧角色显示。拿不到就沿用缓存，不阻塞页面。
    try {
      const me = await api('/admin/profile/me');
      if (me && me.roleCode) sessionStorage.setItem(ROLE_KEY, me.roleCode);
      if (me && me.realName) sessionStorage.setItem(NAME_KEY, me.realName);
    } catch (e) { /* 401 已在 api() 里踢回登录页 */ }
    // 上面那句如果因为 401 把令牌清了，就不能再进应用，
    // 否则会把登录框盖掉、露出一个空壳页面
    if (!token()) return;
    enterApp();
    onReady();
  }
}

function enterApp() {
  $('gate').hidden = true;
  $('app').hidden = false;
  if (window.MOXI_ROLE) MOXI_ROLE.markAuthed();
  // 登录人显示在侧栏底部，由 shell.js 统一渲染，页面不再各写一遍
  if (window.MOXI_SHELL) MOXI_SHELL.syncFoot();
  if (window.MOXI_SHELL) MOXI_SHELL.syncAccount();
  // 先按本地缓存画导航（不等网络，首帧就有菜单），再向服务端要真值纠正一次
  MOXI_ROLE.applyNav();
  MOXI_ROLE.refreshPermissions();
  if (!MOXI_ROLE.guardPage()) return;
}

/* 角色判断都放在 role-guard.js：老页面不走这个文件，权限表得共享 */
const role = () => MOXI_ROLE.role();
const canSeeMoney = () => MOXI_ROLE.canSeeMoney();
const canEdit = () => MOXI_ROLE.canEdit();

/* 防抖：搜索框用 */
function debounce(fn, ms) {
  let timer = null;
  return function (...args) {
    clearTimeout(timer);
    timer = setTimeout(() => fn.apply(this, args), ms);
  };
}
