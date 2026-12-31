const app = getApp();
const api = require('../../utils/request');

Page({
  data: {
    loading: false,
    phone: '',
    needPhone: false,
    // 手动输入是兜底：用户拒绝手机号授权、或基础库太旧拿不到 code 时才展示
    manual: false
  },

  onLoad() {
    // 已经有 token 就不用再登一次；但还没绑手机号的，停在绑定页引导一键绑定
    if (!api.token()) {
      return;
    }
    api.get('/app/member/me')
      .then((me) => {
        if (me && me.phone) {
          wx.switchTab({ url: '/pages/index/index' });
        } else {
          this.setData({ needPhone: true });
        }
      })
      .catch(() => {
        // 401 已在请求层清 token 并跳回登录页，这里不用再处理
      });
  },

  onLogin() {
    if (this.data.loading) {
      return;
    }
    this.setData({ loading: true });
    app.login()
      .then(() => {
        // 登录成功但还没绑手机号，引导绑一次——不绑的话柜台建档的卡找不回来
        return api.get('/app/member/me');
      })
      .then((me) => {
        if (!me.phone) {
          this.setData({ needPhone: true, loading: false });
          return;
        }
        wx.switchTab({ url: '/pages/index/index' });
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({ title: err.message || '登录失败', icon: 'none' });
      });
  },

  /**
   * 微信手机号一键绑定。
   * 新基础库（2.21.2+）回调里给 code，后端用 code 调微信换手机号；
   * 用户拒绝授权时没有 code，切到手动输入兜底。
   */
  onGetPhoneNumber(e) {
    const code = e && e.detail && e.detail.code;
    if (!code) {
      this.setData({ manual: true });
      wx.showToast({ title: '已取消授权，可手动输入手机号', icon: 'none' });
      return;
    }
    if (this.data.loading) {
      return;
    }
    this.setData({ loading: true });
    api.post('/app/member/me/phone-wechat', { code })
      .then((res) => {
        // merged 为真说明这个号原先被柜台建档占着，卡已经并过来了
        if (res && res.merged) {
          wx.showToast({ title: '已找回原有会员卡', icon: 'none' });
        }
        wx.switchTab({ url: '/pages/index/index' });
      })
      .catch((err) => {
        this.setData({ loading: false, manual: true });
        wx.showToast({ title: err.message || '获取手机号失败，请手动输入', icon: 'none' });
      });
  },

  onShowManual() {
    this.setData({ manual: true });
  },

  onPhoneInput(e) {
    this.setData({ phone: e.detail.value });
  },

  onBindPhone() {
    const phone = this.data.phone.trim();
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      wx.showToast({ title: '手机号格式不正确', icon: 'none' });
      return;
    }
    this.setData({ loading: true });
    api.post('/app/member/me/phone', { phone })
      .then((res) => {
        // merged 为真说明这个号原先被柜台建档占着，卡已经并过来了，
        // 值得单独说一句，否则顾客不知道自己的卡怎么突然出现了
        if (res.merged) {
          wx.showToast({ title: '已找回原有会员卡', icon: 'none' });
        }
        wx.switchTab({ url: '/pages/index/index' });
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({ title: err.message || '绑定失败', icon: 'none' });
      });
  },

  onSkip() {
    wx.switchTab({ url: '/pages/index/index' });
  }
});
