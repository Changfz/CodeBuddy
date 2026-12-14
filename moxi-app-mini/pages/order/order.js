const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    order: null,
    items: [],
    paying: false
  },

  onLoad(query) {
    this.id = query.id;
    this.load();
  },

  load() {
    this.setData({ loading: true });
    api.get('/app/orders/' + this.id)
      .then((order) => {
        const st = fmt.orderStatus(order.status);
        this.setData({
          loading: false,
          order: Object.assign({}, order, {
            statusText: st.text,
            statusClass: st.cls,
            totalText: fmt.money(order.totalAmount),
            discountText: fmt.money(order.discountAmount),
            payText: fmt.money(order.payAmount),
            paidText: fmt.money(order.paidAmount),
            createText: fmt.datetime(order.createTime),
            payTimeText: order.payTime ? fmt.datetime(order.payTime) : '',
            canPay: order.status === 0,
            hasDiscount: Number(order.discountAmount) > 0
          }),
          items: (order.items || []).map((it) => Object.assign({}, it, {
            priceText: fmt.money(it.price),
            amountText: fmt.money(it.amount)
          }))
        });
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  onPayBalance() {
    if (this.data.paying) {
      return;
    }
    const order = this.data.order;
    wx.showModal({
      title: '储值余额支付',
      content: '将从您的储值卡扣除 ¥' + order.payText + '，确认支付？',
      confirmText: '确认支付',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        this.doPay();
      }
    });
  },

  doPay() {
    this.setData({ paying: true });
    wx.showLoading({ title: '支付中', mask: true });
    api.post('/app/orders/' + this.id + '/pay-balance')
      .then(() => {
        wx.hideLoading();
        this.setData({ paying: false });
        wx.showToast({ title: '支付成功', icon: 'success' });
        // 支付后要看到最新状态和卡余额，直接重拉而不是本地改
        this.load();
      })
      .catch((err) => {
        wx.hideLoading();
        this.setData({ paying: false });
        wx.showModal({
          title: '支付失败',
          content: err.message || '请稍后重试',
          showCancel: false
        });
      });
  }
});
