const api = require('../../utils/request');
const fmt = require('../../utils/format');

Page({
  data: {
    loading: true,
    projects: [],
    activeProject: null,
    dates: [],
    activeDate: '',
    therapists: [],
    activeTherapistId: 0,
    therapistName: '不限',
    slots: [],
    slotsLoading: false,
    activeSlot: null,
    remark: '',
    canSubmit: false
  },

  onShow() {
    if (typeof this.getTabBar === 'function' && this.getTabBar()) {
      this.getTabBar().sync(2);
    }
  },

  onLoad() {
    this.buildDates();
    this.loadProjects();
  },

  buildDates() {
    const dates = [];
    for (let i = 0; i < 7; i++) {
      const iso = fmt.dayOffset(i);
      dates.push({
        iso,
        label: fmt.dayLabel(iso),
        weekday: fmt.weekday(iso)
      });
    }
    this.setData({ dates, activeDate: dates[0].iso });
  },

  loadProjects() {
    api.get('/app/catalog/projects')
      .then((list) => {
        this.setData({
          loading: false,
          projects: (list || []).map((p) => Object.assign({}, p, {
            priceText: fmt.money(p.price),
            durationText: p.durationMin ? p.durationMin + ' 分钟' : ''
          }))
        });
      })
      .catch((err) => {
        this.setData({ loading: false });
        wx.showToast({ title: err.message || '加载失败', icon: 'none' });
      });
  },

  onProjectTap(e) {
    const project = this.data.projects[e.currentTarget.dataset.index];
    if (!project) {
      return;
    }
    this.setData({
      activeProject: project,
      activeSlot: null,
      activeTherapistId: 0,
      therapistName: '不限'
    }, () => {
      this.loadTherapists();
      this.loadSlots();
    });
  },

  onDateTap(e) {
    const iso = e.currentTarget.dataset.iso;
    if (iso === this.data.activeDate) {
      return;
    }
    // 换日期后已选时段失效，技师也要重查（当天可能没排班）
    this.setData({ activeDate: iso, activeSlot: null, activeTherapistId: 0, therapistName: '不限' },
      () => {
        this.loadTherapists();
        this.loadSlots();
      });
  },

  loadTherapists() {
    api.get('/app/catalog/therapists?date=' + this.data.activeDate)
      .then((list) => this.setData({ therapists: list || [] }))
      .catch(() => this.setData({ therapists: [] }));
  },

  onTherapistTap(e) {
    const id = e.currentTarget.dataset.id;
    const name = e.currentTarget.dataset.name;
    if (id === this.data.activeTherapistId) {
      return;
    }
    this.setData({
      activeTherapistId: id,
      therapistName: id ? name : '不限',
      activeSlot: null
    }, () => this.loadSlots());
  },

  loadSlots() {
    const project = this.data.activeProject;
    if (!project) {
      return;
    }
    let path = '/app/catalog/slots?date=' + this.data.activeDate + '&projectId=' + project.id;
    if (this.data.activeTherapistId) {
      path += '&therapistId=' + this.data.activeTherapistId;
    }

    this.setData({ slotsLoading: true });
    api.get(path)
      .then((list) => {
        // 不限技师时同一条时间会有多行，合并成一条；
        // 优先留「可约」的那行，否则会把空档显示成已满
        const merged = [];
        const indexOf = {};
        (list || []).forEach((s) => {
          const key = s.startTime;
          const view = Object.assign({}, s, {
            timeText: (s.startTime || '').slice(0, 5),
            endText: (s.endTime || '').slice(0, 5)
          });
          if (!(key in indexOf)) {
            indexOf[key] = merged.length;
            merged.push(view);
            return;
          }
          const at = indexOf[key];
          if (!merged[at].available && view.available) {
            merged[at] = view;
          }
        });
        this.setData({ slotsLoading: false, slots: merged });
      })
      .catch((err) => {
        this.setData({ slotsLoading: false, slots: [] });
        wx.showToast({ title: err.message || '时段加载失败', icon: 'none' });
      });
  },

  onSlotTap(e) {
    const slot = this.data.slots[e.currentTarget.dataset.index];
    if (!slot || !slot.available) {
      return;
    }
    this.setData({ activeSlot: slot }, () => this.checkSubmit());
  },

  onRemarkInput(e) {
    this.setData({ remark: e.detail.value });
  },

  checkSubmit() {
    this.setData({
      canSubmit: !!(this.data.activeProject && this.data.activeSlot)
    });
  },

  onSubmit() {
    const project = this.data.activeProject;
    const slot = this.data.activeSlot;
    if (!project || !slot) {
      wx.showToast({ title: '请选择项目和时段', icon: 'none' });
      return;
    }
    if (!api.ensureLogin()) {
      return;
    }

    wx.showLoading({ title: '提交中', mask: true });
    api.post('/app/appointments', {
      projectId: project.id,
      therapistId: slot.therapistId,
      therapistName: slot.therapistName,
      appointDate: this.data.activeDate,
      startTime: slot.startTime,
      remark: this.data.remark || null
    })
      .then(() => {
        wx.hideLoading();
        wx.showToast({ title: '预约成功', icon: 'success' });
        setTimeout(() => {
          wx.redirectTo({ url: '/pages/appointments/appointments' });
        }, 800);
      })
      .catch((err) => {
        wx.hideLoading();
        wx.showToast({ title: err.message || '预约失败', icon: 'none' });
        // 失败多半是时段被抢，重拉一次让顾客看到最新状态
        this.loadSlots();
      });
  }
});
