const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    filter: '',
    filters: [
      { value: '', label: '全部' },
      { value: 0, label: '待支付' },
      { value: 1, label: '已支付' },
      { value: 4, label: '已取消' }
    ],
    orders: []
  },

  onLoad() {
    this.load();
  },

  onShow() {
    if (!this.data.loading) {
      this.load();
    }
  },

  onPullDownRefresh() {
    this.load().then(() => wx.stopPullDownRefresh());
  },

  load() {
    let path = '/app/orders';
    if (this.data.filter !== '') {
      path += '?status=' + this.data.filter;
    }
    this.setData({ loading: true });
    return api.get(path)
      .then((list) => {
        this.setData({
          loading: false,
          orders: (list || []).map((o) => {
            const st = fmt.orderStatus(o.status);
            return Object.assign({}, o, {
              statusText: st.text,
              statusClass: st.cls,
              payText: fmt.money(o.payAmount),
              timeText: fmt.datetime(o.createTime),
              // 只有待支付的单才给「去支付」，其余点进详情看明细
              canPay: o.status === 0
            });
          })
        });
      })
      .catch((err) => {
        this.setData({ loading: false, orders: [] });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  onFilterTap(e) {
    // dataset 里拿到的可能是字符串，统一转成数字再比，
    // 否则「0 === '0'」为假，点同一个筛选会白拉一次
    const raw = e.currentTarget.dataset.value;
    const value = raw === '' || raw === undefined || raw === null ? '' : Number(raw);
    if (value === this.data.filter) {
      return;
    }
    this.setData({ filter: value }, () => this.load());
  },

  goOrder(e) {
    wx.navigateTo({ url: '/pages/order/order?id=' + e.currentTarget.dataset.id });
  }
});
