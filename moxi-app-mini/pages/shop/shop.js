const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    tab: 'goods',
    categories: [],
    activeCategory: 0,
    goods: [],
    cards: [],
    keyword: ''
  },

  onShow() {
    if (typeof this.getTabBar === 'function' && this.getTabBar()) {
      this.getTabBar().sync(1);
    }
  },

  onLoad() {
    this.loadCategories();
    this.loadGoods();
    this.loadCards();
  },

  onPullDownRefresh() {
    Promise.all([this.loadCategories(), this.loadGoods(), this.loadCards()])
      .then(() => wx.stopPullDownRefresh());
  },

  loadCategories() {
    return api.get('/app/catalog/goods/categories')
      .then((list) => {
        // 首项固定是「全部」，否则取消筛选要再点一次很别扭
        this.setData({
          categories: [{ id: 0, name: '全部' }].concat(list || [])
        });
      })
      .catch(() => {
        this.setData({ categories: [{ id: 0, name: '全部' }] });
      });
  },

  loadGoods() {
    const cat = this.data.activeCategory;
    let path = '/app/catalog/goods';
    const params = [];
    if (cat) {
      params.push('categoryId=' + cat);
    }
    if (this.data.keyword) {
      params.push('keyword=' + encodeURIComponent(this.data.keyword));
    }
    if (params.length) {
      path += '?' + params.join('&');
    }

    this.setData({ loading: true });
    return api.get(path)
      .then((list) => {
        this.setData({
          loading: false,
          goods: (list || []).map((g) => Object.assign({}, g, {
            minPriceText: fmt.money(g.minPrice),
            // 「¥xx 起」只在有多个规格时才说，单规格直接给价更清楚
            priceLabel: g.skuCount > 1 ? '起' : '',
            soldOut: !g.stock || g.stock <= 0,
            // 库里存的是相对路径，不能直接当图片地址；按 SPU 走公开出图接口
            imageUrl: g.mainImage ? api.BASE + '/app/catalog/goods/' + g.id + '/image' : ''
          }))
        });
      })
      .catch((err) => {
        this.setData({ loading: false, goods: [] });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  /** 卡项也在商城卖：后端支持 CARD 下单，不能让顾客只能到柜台办卡。 */
  loadCards() {
    return api.get('/app/catalog/cards')
      .then((list) => {
        this.setData({
          cards: (list || []).map((c) => Object.assign({}, c, {
            priceText: fmt.money(c.price),
            typeText: fmt.cardType(c.cardType),
            // 次卡说清几次，储值卡说到账多少，套餐卡只有价
            valueText: c.cardType === 'TIMES'
              ? c.times + ' 次'
              : c.cardType === 'STORED' && c.faceValue
                ? '到账 ' + fmt.money(c.faceValue) + ' 元'
                : '',
            validText: c.validDays ? c.validDays + ' 天有效' : '永久有效'
          }))
        });
      })
      .catch(() => this.setData({ cards: [] }));
  },

  onTabTap(e) {
    const tab = e.currentTarget.dataset.tab;
    if (tab === this.data.tab) {
      return;
    }
    this.setData({ tab });
  },

  onCategoryTap(e) {
    const id = e.currentTarget.dataset.id;
    if (id === this.data.activeCategory) {
      return;
    }
    this.setData({ activeCategory: id }, () => this.loadGoods());
  },

  onSearchInput(e) {
    this.setData({ keyword: e.detail.value });
  },

  onSearch() {
    this.loadGoods();
  },

  onClearSearch() {
    this.setData({ keyword: '' }, () => this.loadGoods());
  },

  goGoods(e) {
    wx.navigateTo({ url: '/pages/goods/goods?id=' + e.currentTarget.dataset.id });
  },

  onBuyCard(e) {
    const card = this.data.cards[e.currentTarget.dataset.index];
    if (!card) {
      return;
    }
    if (!api.ensureLogin()) {
      return;
    }

    wx.showModal({
      title: '确认购买',
      content: card.name + '\n' + card.priceText + ' 元'
        + (card.valueText ? '\n' + card.valueText : '')
        + '\n\n购买后请到店付款，卡项在收款后自动生效。',
      confirmText: '提交订单',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        this.doBuyCard(card);
      }
    });
  },

  doBuyCard(card) {
    wx.showLoading({ title: '提交中', mask: true });
    api.post('/app/orders', {
      items: [{
        itemType: 'CARD',
        itemId: card.id,
        quantity: 1
      }]
    })
      .then((order) => {
        wx.hideLoading();
        wx.navigateTo({ url: '/pages/order/order?id=' + order.id });
      })
      .catch((err) => {
        wx.hideLoading();
        wx.showToast({ title: err.message || '下单失败', icon: 'none' });
      });
  }
});
