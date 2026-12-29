const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    goods: null,
    skus: [],
    activeSku: null,
    quantity: 1,
    totalText: '0'
  },

  onLoad(query) {
    this.id = query.id;
    this.load();
  },

  load() {
    api.get('/app/catalog/goods/' + this.id)
      .then((goods) => {
        const skus = (goods.skus || []).map((s) => Object.assign({}, s, {
          priceText: fmt.money(s.price)
        }));
        // 默认选中第一个有货的规格，全都售罄就选第一个（让顾客看到价格，但按钮禁用）
        let active = skus.find((s) => !s.soldOut);
        if (!active && skus.length) {
          active = skus[0];
        }
        goods.imageUrl = goods.mainImage
          ? api.BASE + '/app/catalog/goods/' + goods.id + '/image'
          : '';
        this.setData({
          loading: false,
          goods,
          skus,
          activeSku: active
        }, () => this.recalc());
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  recalc() {
    const sku = this.data.activeSku;
    const qty = this.data.quantity;
    if (!sku) {
      this.setData({ totalText: '0' });
      return;
    }
    this.setData({ totalText: fmt.money(Number(sku.price) * qty) });
  },

  onSkuTap(e) {
    const sku = this.data.skus[e.currentTarget.dataset.index];
    if (!sku || sku.soldOut) {
      return;
    }
    // 换规格时数量归 1：上一个规格能买 3 件，不代表这个也能
    this.setData({ activeSku: sku, quantity: 1 }, () => this.recalc());
  },

  onMinus() {
    if (this.data.quantity <= 1) {
      return;
    }
    this.setData({ quantity: this.data.quantity - 1 }, () => this.recalc());
  },

  onPlus() {
    const sku = this.data.activeSku;
    if (!sku) {
      return;
    }
    // 不能超过库存，否则下单时才报错，体验很差
    if (sku.stock != null && this.data.quantity >= sku.stock) {
      wx.showToast({ title: '库存仅剩 ' + sku.stock + ' 件', icon: 'none' });
      return;
    }
    this.setData({ quantity: this.data.quantity + 1 }, () => this.recalc());
  },

  onBuy() {
    const sku = this.data.activeSku;
    if (!sku) {
      wx.showToast({ title: '请选择规格', icon: 'none' });
      return;
    }
    if (sku.soldOut) {
      wx.showToast({ title: '该规格已售罄', icon: 'none' });
      return;
    }
    if (!api.ensureLogin()) {
      return;
    }

    wx.showLoading({ title: '提交中', mask: true });
    api.post('/app/orders', {
      items: [{
        itemType: 'GOODS',
        itemId: sku.id,
        quantity: this.data.quantity
      }]
    })
      .then((order) => {
        wx.hideLoading();
        wx.redirectTo({ url: '/pages/order/order?id=' + order.id });
      })
      .catch((err) => {
        wx.hideLoading();
        wx.showToast({ title: err.message || '下单失败', icon: 'none' });
      });
  }
});
