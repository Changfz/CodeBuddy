const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    notices: []
  },

  onLoad() {
    this.load();
  },

  load() {
    this.setData({ loading: true });
    api.get('/app/notices?limit=30')
      .then((list) => {
        this.setData({
          loading: false,
          notices: (list || []).map((n) => Object.assign({}, n, {
            timeText: fmt.datetime(n.sendTime || n.createTime),
            unread: n.sendStatus !== 3
          }))
        });
      })
      .catch((err) => {
        this.setData({ loading: false, notices: [] });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  onTapNotice(e) {
    const index = e.currentTarget.dataset.index;
    const notice = this.data.notices[index];
    if (!notice) {
      return;
    }

    wx.showModal({
      title: notice.title || '消息',
      content: notice.content || '',
      showCancel: false,
      confirmText: '知道了',
      success: () => {
        if (!notice.unread) {
          return;
        }
        // 已读只是状态位，失败也不打断阅读，下次进来再标
        api.post('/app/notices/' + notice.id + '/read')
          .then(() => {
            this.setData({ ['notices[' + index + '].unread']: false });
          })
          .catch(() => {});
      }
    });
  }
});
