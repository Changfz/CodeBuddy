const app = getApp();
const api = require('../../utils/request');

Page({
  data: {
    loading: false,
    phone: '',
    needPhone: false
  },

  onLoad() {
    // 已经有 token 就不用再登一次
    if (api.token()) {
      wx.switchTab({ url: '/pages/index/index' });
    }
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
