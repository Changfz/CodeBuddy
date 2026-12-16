Component({
  data: {
    selected: 0,
    // 每次真正切页才 +1，用来重启 CSS 动画（-1 表示还没开始动）
    animTick: -1,
    list: [
      {
        pagePath: '/pages/index/index',
        text: '首页',
        iconGray: '/images/tab/home.png',
        iconDark: '/images/tab/home-dark.png',
        iconFill: '/images/tab/home-fill.png'
      },
      {
        pagePath: '/pages/shop/shop',
        text: '商城',
        iconGray: '/images/tab/shop.png',
        iconDark: '/images/tab/shop-dark.png',
        iconFill: '/images/tab/shop-fill.png'
      },
      {
        pagePath: '/pages/booking/booking',
        text: '预约',
        iconGray: '/images/tab/booking.png',
        iconDark: '/images/tab/booking-dark.png',
        iconFill: '/images/tab/booking-fill.png'
      },
      {
        pagePath: '/pages/mine/mine',
        text: '我的',
        iconGray: '/images/tab/mine.png',
        iconDark: '/images/tab/mine-dark.png',
        iconFill: '/images/tab/mine-fill.png'
      }
    ]
  },

  lifetimes: {
    attached() {
      const pages = getCurrentPages();
      const cur = pages[pages.length - 1];
      if (!cur) return;
      const idx = this.data.list.findIndex((item) => item.pagePath === '/' + cur.route);
      if (idx >= 0) {
        this.setData({ selected: idx });
      }
    }
  },

  methods: {
    /** 页面 onShow 调用：只在真正换 tab 时播一次动画，从子页面返回不重播。 */
    sync(index) {
      const app = getApp();
      const prev = app.globalData.tabIndex;
      app.globalData.tabIndex = index;
      const changed = prev !== undefined && prev !== index;
      this.setData({
        selected: index,
        animTick: changed ? this.data.animTick + 1 : this.data.animTick
      });
    },

    switchTab(e) {
      const index = e.currentTarget.dataset.index;
      const item = this.data.list[index];
      if (!item) return;
      if (index === this.data.selected) return;
      wx.switchTab({ url: item.pagePath });
    }
  }
});
