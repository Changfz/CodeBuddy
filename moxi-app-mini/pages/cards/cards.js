const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    filter: 0,
    filters: [
      { value: 0, label: '全部' },
      { value: 1, label: '生效中' },
      { value: 2, label: '已用完' },
      { value: 3, label: '已过期' }
    ],
    cards: []
  },

  onLoad() {
    this.load();
  },

  onShow() {
    // 从卡详情退款回来要能看到最新状态
    if (!this.data.loading) {
      this.load();
    }
  },

  load() {
    const status = this.data.filter;
    const path = '/app/cards' + (status ? '?status=' + status : '');
    this.setData({ loading: true });
    api.get(path)
      .then((list) => {
        this.setData({
          loading: false,
          cards: (list || []).map((c) => this.decorate(c))
        });
      })
      .catch((err) => {
        this.setData({ loading: false, cards: [] });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  decorate(card) {
    const isStored = card.cardType === 'STORED';
    const isTimes = card.cardType === 'TIMES' || card.cardType === 'PACKAGE';
    const st = fmt.cardStatus(card.status);
    return Object.assign({}, card, {
      typeText: fmt.cardType(card.cardType),
      statusText: st.text,
      statusClass: st.cls,
      balanceText: isStored ? fmt.money(card.balance) : null,
      timesText: isTimes ? (card.remainingTimes || 0) + ' / ' + (card.totalTimes || 0) : null,
      expireText: card.expireTime ? fmt.datetime(card.expireTime).slice(0, 10) + ' 到期' : '永久有效',
      // 已用完/过期的卡置灰，但不隐藏——顾客要能查到历史
      dimmed: card.status !== 1
    });
  },

  onFilterTap(e) {
    const value = Number(e.currentTarget.dataset.value);
    if (value === this.data.filter) {
      return;
    }
    this.setData({ filter: value }, () => this.load());
  },

  goCard(e) {
    wx.navigateTo({ url: '/pages/card/card?id=' + e.currentTarget.dataset.id });
  }
});
