(() => {
  'use strict';
  const TOKEN_KEY = 'moxi.cashier.token';
  const NAME_KEY = 'moxi.cashier.name';
  const ROLE_KEY = 'moxi.cashier.role';
  const rawNext = new URLSearchParams(location.search).get('next') || '';
  const next = rawNext.startsWith('/') && !rawNext.startsWith('//') && rawNext !== '/login.html'
    ? rawNext : '/index.html';
  // 已有登录态就直接进后台；令牌失效时后台会 401 并再跳回来。
  try {
    if (sessionStorage.getItem(TOKEN_KEY)) { location.replace(next); return; }
  } catch { /* 隐私模式忽略 */ }

  // 真实登录：走管理端 /admin/auth/login，成功后保存令牌并跳转。
  const authenticate = async ({ account, password }) => {
    let res;
    try {
      res = await fetch('/admin/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: account, password })
      });
    } catch {
      throw new Error('网络不通，请检查服务是否在运行');
    }
    let body = null;
    try { body = await res.json(); } catch { /* 非 JSON */ }
    if (!body) throw new Error('服务返回 ' + res.status);
    if (typeof body.code === 'number' && body.code !== 0) {
      throw new Error(body.message || '登录失败');
    }
    const data = body.data;
    if (!data || !data.token) throw new Error('登录失败');
    sessionStorage.setItem(TOKEN_KEY, data.token);
    sessionStorage.setItem(NAME_KEY, data.realName || account || 'admin');
    sessionStorage.setItem(ROLE_KEY, data.roleCode || 'ADMIN');
    location.replace(next);
  };
  const form = document.querySelector('#loginForm');
  const account = form.elements.account;
  const password = form.elements.password;
  const remember = document.querySelector('#remember');
  const toggle = document.querySelector('#togglePassword');
  const submit = document.querySelector('#submitButton');
  const message = document.querySelector('#message');
  const key = 'moxa:remembered-account';

  // 隐私浏览或本地文件可能不允许使用 localStorage，登录本身不依赖它。
  try {
    account.value = localStorage.getItem(key) || '';
    remember.checked = !!account.value;
  } catch { remember.closest('label').hidden = true; }

  function storeAccount(value) {
    try {
      if (value) localStorage.setItem(key, value);
      else localStorage.removeItem(key);
    } catch { remember.checked = false; }
  }
  remember.addEventListener('change', () => {
    if (!remember.checked) storeAccount('');
  });
  toggle.addEventListener('click', () => {
    const visible = password.type === 'text';
    password.type = visible ? 'password' : 'text';
    toggle.setAttribute('aria-label', visible ? '显示密码' : '隐藏密码');
  });
  document.querySelector('#forgot').addEventListener('click', () => document.querySelector('#help').showModal());

  function notify(text = '', state = 'error') {
    message.dataset.state = state;
    message.textContent = text;
  }
  // 外壳退出登录时留的一句话，在登录页补上
  try {
    const flash = sessionStorage.getItem('moxi.flash');
    if (flash) { sessionStorage.removeItem('moxi.flash'); notify(flash, 'demo'); }
  } catch { /* 忽略 */ }
  for (const field of [account, password]) {
    field.addEventListener('input', () => {
      field.removeAttribute('aria-invalid');
      notify();
    });
  }
  form.addEventListener('submit', async event => {
    event.preventDefault();
    if (submit.disabled) return;
    const user = account.value.trim();
    if (!user || !password.value) {
      const field = !user ? account : password;
      field.setAttribute('aria-invalid', 'true');
      notify(!user ? '请输入账号' : '请输入密码');
      field.focus();
      return;
    }
    notify();
    if (!authenticate) {
      storeAccount(remember.checked ? user : '');
      notify('演示模式，尚未连接登录服务', 'demo');
      return;
    }
    submit.disabled = true;
    submit.firstElementChild.textContent = '登录中…';
    try {
      await authenticate({ account: user, password: password.value });
      storeAccount(remember.checked ? user : '');
    } catch (error) {
      notify((error && error.message) || '登录失败，请检查账号和密码后重试');
    } finally {
      submit.firstElementChild.textContent = '登录';
      submit.disabled = false;
    }
  });
  submit.disabled = false;
})();
