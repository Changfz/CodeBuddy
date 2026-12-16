const app = getApp();
const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    logged: false,
    home: null,
    levelName: '普通会员',
    balance: '0',
    remainingTimes: 0,
    points: 0,
    unread: 0,
    nextAppoint: null
  },

  onShow() {
    if (typeof this.getTabBar === 'function' && this.getTabBar()) {
      this.getTabBar().sync(0);
    }
    this.load();
  },

  onPullDownRefresh() {
    this.load().then(() => wx.stopPullDownRefresh());
  },

  load() {
    if (!api.token()) {
      this.setData({ loading: false, logged: false });
      return Promise.resolve();
    }

    // 先渲染上次的缓存，再拉新的，避免从别的页面回来白屏闪一下
    if (!this.data.home && app.globalData.home) {
      this.apply(app.globalData.home);
    }

    return api.get('/app/home')
      .then((data) => {
        app.globalData.home = data;
        this.apply(data);
      })
      .catch((err) => {
        this.setData({ loading: false });
        // 登录过期会被 request 层跳走，这里只处理真正的失败
        if (err.message !== '登录已过期') {
          wx.showToast({ title: err.message || '加载失败', icon: 'none' });
        }
      });
  },

  apply(data) {
    const cards = data.cards || {};
    const next = data.nextAppointment;

    this.setData({
      loading: false,
      logged: true,
      home: data,
      levelName: (data.level && data.level.name) || '普通会员',
      balance: fmt.money(cards.balance || 0),
      remainingTimes: cards.remainingTimes || 0,
      points: data.points || 0,
      unread: data.unreadNotices || 0,
      nextAppoint: next ? {
        date: next.appointDate,
        // 后端给的是 10:30:00，首页只要时分
        time: (next.startTime || '').slice(0, 5),
        weekday: fmt.weekday(next.appointDate),
        label: fmt.dayLabel(next.appointDate)
      } : null
    });
  },

  goLogin() {
    wx.navigateTo({ url: '/pages/login/login' });
  },

  goBooking() {
    wx.switchTab({ url: '/pages/booking/booking' });
  },

  goCards() {
    wx.navigateTo({ url: '/pages/cards/cards' });
  },

  goShop() {
    wx.switchTab({ url: '/pages/shop/shop' });
  },

  goOrders() {
    wx.navigateTo({ url: '/pages/orders/orders' });
  },

  goNotices() {
    wx.navigateTo({ url: '/pages/notices/notices' });
  },

  goAppointments() {
    wx.navigateTo({ url: '/pages/appointments/appointments' });
  }
});
