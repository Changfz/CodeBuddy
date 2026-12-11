/* 后台页面公共脚本：登录门、请求封装、格式化、抽屉、toast。
   五个页面各自复制过一份，改一处要改五遍，所以收到这里。 */

const $ = (id) => document.getElementById(id);
const TOKEN_KEY = 'moxi.cashier.token';
const NAME_KEY = 'moxi.cashier.name';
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
  if (!silent) toast('已退出');
  $('app').hidden = true;
  $('gate').hidden = false;
  const u = $('username');
  if (u) u.focus();
}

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
  if (res.status === 401 || res.status === 403) {
    logout(true);
    throw new Error('登录已过期，请重新登录');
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

  const out = $('logoutBtn');
  if (out) out.addEventListener('click', () => logout());

  const mask = $('drawerMask');
  if (mask) mask.addEventListener('click', closeDrawer);
  const close = $('drawerClose');
  if (close) close.addEventListener('click', closeDrawer);
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') closeDrawer();
  });

  if (token()) {
    enterApp();
    onReady();
  }
}

function enterApp() {
  $('gate').hidden = true;
  $('app').hidden = false;
  const who = $('whoName');
  if (who) who.textContent = sessionStorage.getItem(NAME_KEY) || 'admin';
}

/* 防抖：搜索框用 */
function debounce(fn, ms) {
  let timer = null;
  return function (...args) {
    clearTimeout(timer);
    timer = setTimeout(() => fn.apply(this, args), ms);
  };
}
