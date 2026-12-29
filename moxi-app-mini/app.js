const api = require('./utils/request');

App({
  globalData: {
    // 首页聚合数据缓存一份，从别的页返回首页时先渲染缓存再刷新，
    // 避免每次回来都白屏闪一下
    home: null,
    // 当前选中的底部 tab 下标，用于判断是否真的换了 tab（决定是否重播动效）
    tabIndex: undefined
  },

  onLaunch() {
    // 有 token 就静默续一次，顺便把会员号校准；
    // 失败不打断启动——顾客没登录也能看商城和项目
    if (api.token()) {
      api.get('/app/member/me')
        .then((me) => {
          if (me && me.id) {
            wx.setStorageSync('moxi.memberId', me.id);
          }
        })
        .catch(() => {
          // 过期会在 request 层统一清 token，这里不用再处理
        });
    }
  },

  /** 统一登录：拿 code 换 token。页面调这个，不要各自写 wx.login。 */
  login() {
    return new Promise((resolve, reject) => {
      wx.login({
        success(res) {
          if (!res.code) {
            reject(new Error('微信登录失败'));
            return;
          }
          api.post('/app/auth/login', { code: res.code })
            .then((data) => {
              api.setToken(data.token, data.memberId);
              resolve(data);
            })
            .catch(reject);
        },
        fail() {
          reject(new Error('微信登录失败'));
        }
      });
    });
  }
});
