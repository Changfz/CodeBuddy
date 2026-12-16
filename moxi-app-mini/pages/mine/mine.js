const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    logged: false,
    me: null,
    phoneText: '',
    levelName: '普通会员',
    balanceText: '0',
    remainingTimes: 0,
    points: 0,
    counts: { cards: 0, orders: 0, appointments: 0 }
  },

  onShow() {
    if (typeof this.getTabBar === 'function' && this.getTabBar()) {
      this.getTabBar().sync(3);
    }
    const logged = !!api.token();
    this.setData({ logged });
    if (logged) {
      this.load();
    } else {
      this.setData({ loading: false, me: null });
    }
  },

  onPullDownRefresh() {
    if (!this.data.logged) {
      wx.stopPullDownRefresh();
      return;
    }
    this.load().then(() => wx.stopPullDownRefresh());
  },

  load() {
    this.setData({ loading: true });
    return Promise.all([
      api.get('/app/home'),
      api.get('/app/member/me'),
      api.get('/app/cards'),
      api.get('/app/orders?limit=50'),
      api.get('/app/appointments')
    ])
      .then(([home, me, cards, orders, appointments]) => {
        const homeCards = (home && home.cards) || {};
        this.setData({
          loading: false,
          me,
          phoneText: me.phone ? fmt.maskPhone(me.phone) : '未绑定手机号',
          levelName: (home && home.level && home.level.name) || '普通会员',
          balanceText: fmt.money(homeCards.balance || 0),
          remainingTimes: homeCards.remainingTimes || 0,
          points: (home && home.points) || 0,
          counts: {
            cards: (cards || []).length,
            orders: (orders || []).length,
            appointments: (appointments || []).filter((a) => a.status === 0 || a.status === 1).length
          }
        });
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  goLogin() {
    api.toLogin();
  },

  goCards() {
    wx.navigateTo({ url: '/pages/cards/cards' });
  },

  goOrders() {
    wx.navigateTo({ url: '/pages/orders/orders' });
  },

  goAppointments() {
    wx.navigateTo({ url: '/pages/appointments/appointments' });
  },

  goNotices() {
    wx.navigateTo({ url: '/pages/notices/notices' });
  },

  onLogout() {
    wx.showModal({
      title: '退出登录',
      content: '退出后需要重新授权才能查看会员信息。',
      confirmText: '退出',
      confirmColor: '#a8412c',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api.clearToken();
        this.setData({
          logged: false,
          me: null,
          levelName: '普通会员',
          balanceText: '0',
          remainingTimes: 0,
          points: 0,
          counts: { cards: 0, orders: 0, appointments: 0 }
        });
        wx.showToast({ title: '已退出', icon: 'success' });
      }
    });
  }
});
