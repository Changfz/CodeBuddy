const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    card: null,
    transactions: []
  },

  onLoad(query) {
    this.id = query.id;
    this.load();
  },

  load() {
    this.setData({ loading: true });
    Promise.all([
      api.get('/app/cards/' + this.id),
      api.get('/app/transactions?memberCardId=' + this.id + '&limit=50')
    ])
      .then(([card, transactions]) => {
        const isStored = card.cardType === 'STORED';
        const isTimes = card.cardType === 'TIMES' || card.cardType === 'PACKAGE';
        const st = fmt.cardStatus(card.status);
        this.setData({
          loading: false,
          card: Object.assign({}, card, {
            typeText: fmt.cardType(card.cardType),
            statusText: st.text,
            balanceText: isStored ? fmt.money(card.balance) : null,
            timesText: isTimes ? (card.remainingTimes || 0) + ' / ' + (card.totalTimes || 0) : null,
            totalText: isStored ? fmt.money(card.totalAmount) : null,
            expireText: card.expireTime
              ? fmt.datetime(card.expireTime).slice(0, 10) + ' 到期'
              : '永久有效',
            isStored,
            isTimes
          }),
          transactions: (transactions || []).map((t) => this.decorateTx(t))
        });
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  decorateTx(tx) {
    const bizText = {
      CARD_CONSUME: '卡内扣次',
      DEPOSIT: '充值',
      CONSUME_BALANCE: '余额消费',
      REFUND: '退款',
      ADJUST: '人工调整'
    }[tx.bizType] || tx.bizType;

    // 扣次是负向，充值/退款是正向——用符号和颜色区分，不靠顾客读文案
    let amountText = '';
    let positive = false;
    if (tx.changeAmount != null && Number(tx.changeAmount) !== 0) {
      const v = Number(tx.changeAmount);
      positive = v > 0;
      amountText = (positive ? '+' : '-') + fmt.money(Math.abs(v));
    } else if (tx.changeTimes != null && tx.changeTimes !== 0) {
      positive = tx.changeTimes > 0;
      amountText = (positive ? '+' : '') + tx.changeTimes + ' 次';
    }

    return Object.assign({}, tx, {
      bizText,
      amountText,
      positive,
      timeText: tx.createdAt ? fmt.datetime(tx.createdAt) : ''
    });
  }
});
