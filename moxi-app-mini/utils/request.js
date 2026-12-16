/**
 * 请求层。
 *
 * 只有一件事必须守住：token 过期时不能把「未登录」当成「接口挂了」。
 * 后台返回 401 或 code=401，这里统一清 token 并跳登录页，页面不用各写一遍。
 */

// 真机预览用电脑的局域网 IP（手机与电脑需在同一 Wi-Fi）；换网络后改这里
const BASE = 'http://10.83.65.69:8082';
const TOKEN_KEY = 'moxi.token';
const MEMBER_KEY = 'moxi.memberId';

function token() {
  return wx.getStorageSync(TOKEN_KEY) || '';
}

function setToken(value, memberId) {
  wx.setStorageSync(TOKEN_KEY, value);
  if (memberId) {
    wx.setStorageSync(MEMBER_KEY, memberId);
  }
}

function clearToken() {
  wx.removeStorageSync(TOKEN_KEY);
  wx.removeStorageSync(MEMBER_KEY);
}

function memberId() {
  return wx.getStorageSync(MEMBER_KEY) || '';
}

/** 登录页只有一个，跳之前先看看是不是已经在了，免得连跳两次。 */
function toLogin() {
  const pages = getCurrentPages();
  const current = pages.length ? pages[pages.length - 1].route : '';
  if (current === 'pages/login/login') {
    return;
  }
  wx.navigateTo({ url: '/pages/login/login' });
}

function request(path, options) {
  const opts = options || {};
  const header = Object.assign({ 'Content-Type': 'application/json' }, opts.header || {});
  const t = token();
  if (t) {
    header.Authorization = 'Bearer ' + t;
  }

  return new Promise((resolve, reject) => {
    wx.request({
      url: BASE + path,
      method: opts.method || 'GET',
      data: opts.data,
      header,
      timeout: 15000,
      success(res) {
        const body = res.data || {};

        // 401：token 过期或被改过。清掉再跳登录，不能当成业务错误提示给顾客。
        if (res.statusCode === 401 || body.code === 401) {
          clearToken();
          toLogin();
          reject(new Error('登录已过期'));
          return;
        }

        if (body.code === 0) {
          resolve(body.data);
          return;
        }

        const message = body.message || '请求失败';
        // 不弹窗，交给调用方决定要不要提示——列表页某个字段失败不该打断整页
        reject(new Error(message));
      },
      fail(err) {
        reject(new Error(err && err.errMsg ? '网络异常，请稍后重试' : '网络异常'));
      }
    });
  });
}

/** 需要登录的接口先确认有 token，省一次注定 401 的往返。 */
function ensureLogin() {
  if (!token()) {
    toLogin();
    return false;
  }
  return true;
}

module.exports = {
  BASE,
  request,
  token,
  setToken,
  clearToken,
  memberId,
  ensureLogin,
  toLogin,
  get: (path) => request(path),
  post: (path, data) => request(path, { method: 'POST', data })
};
