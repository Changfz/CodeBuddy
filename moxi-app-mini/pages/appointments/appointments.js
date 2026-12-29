const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    filter: -1,
    filters: [
      { value: -1, label: '全部' },
      { value: 0, label: '待确认' },
      { value: 1, label: '已确认' },
      { value: 4, label: '已取消' }
    ],
    appointments: []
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
    this.setData({ loading: true });
    return api.get('/app/appointments')
      .then((list) => {
        const all = (list || []).map((a) => {
          const st = fmt.appointStatus(a.status);
          return Object.assign({}, a, {
            statusText: st.text,
            statusClass: st.cls,
            dateLabel: fmt.dayLabel(a.appointDate),
            weekday: fmt.weekday(a.appointDate),
            startText: (a.startTime || '').slice(0, 5),
            endText: (a.endTime || '').slice(0, 5),
            // 只有「待确认/已确认」能取消；已到店再取消没有意义
            cancellable: a.status === 0 || a.status === 1
          });
        });

        const filter = this.data.filter;
        this.setData({
          loading: false,
          appointments: filter === -1 ? all : all.filter((a) => a.status === filter)
        });
      })
      .catch((err) => {
        this.setData({ loading: false, appointments: [] });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  onFilterTap(e) {
    const value = Number(e.currentTarget.dataset.value);
    if (value === this.data.filter) {
      return;
    }
    this.setData({ filter: value }, () => this.load());
  },

  onCancel(e) {
    const id = e.currentTarget.dataset.id;
    wx.showModal({
      title: '取消预约',
      content: '确定要取消这次预约吗？',
      confirmText: '确定取消',
      confirmColor: '#a8412c',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        wx.showLoading({ title: '处理中', mask: true });
        api.post('/app/appointments/' + id + '/cancel', {})
          .then(() => {
            wx.hideLoading();
            wx.showToast({ title: '已取消', icon: 'success' });
            this.load();
          })
          .catch((err) => {
            wx.hideLoading();
            wx.showToast({ title: err.message || '取消失败', icon: 'none' });
          });
      }
    });
  },

  goBooking() {
    wx.switchTab({ url: '/pages/booking/booking' });
  }
});
