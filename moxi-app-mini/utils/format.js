/**
 * 格式化工具。金额一律按「分」算完再转字符串，避免 0.1+0.2 那种误差。
 */

/** 元 → 显示用字符串：整数不带小数点，小数保留两位。 */
function money(value) {
  const n = Number(value);
  if (!isFinite(n)) {
    return '0';
  }
  const cents = Math.round(n * 100);
  if (cents % 100 === 0) {
    return String(cents / 100);
  }
  return (cents / 100).toFixed(2);
}

/** 手机号脱敏：135****1111。列表里展示用。 */
function maskPhone(phone) {
  if (!phone || phone.length !== 11) {
    return phone || '';
  }
  return phone.slice(0, 3) + '****' + phone.slice(7);
}

/** ISO 时间 → 2026-12-14 10:30 */
function datetime(value) {
  if (!value) {
    return '';
  }
  const s = String(value).replace('T', ' ');
  return s.slice(0, 16);
}

/** ISO 时间 → 12-14 */
function date(value) {
  if (!value) {
    return '';
  }
  return String(value).replace('T', ' ').slice(5, 10);
}

/** 今天起第 n 天的 YYYY-MM-DD，预约页选日期用。 */
function dayOffset(n) {
  const d = new Date();
  d.setDate(d.getDate() + n);
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return d.getFullYear() + '-' + m + '-' + day;
}

/** 星期几，预约页日期条上显示。 */
function weekday(isoDate) {
  const names = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
  const d = new Date(isoDate.replace(/-/g, '/'));
  return names[d.getDay()];
}

/** 日期条上的「今天/明天/12-16」。 */
function dayLabel(isoDate) {
  const today = dayOffset(0);
  const tomorrow = dayOffset(1);
  if (isoDate === today) {
    return '今天';
  }
  if (isoDate === tomorrow) {
    return '明天';
  }
  return isoDate.slice(5);
}

/** 订单状态 → 文案与标签色。与库注释、后台 orders.html 的 STATUS 表一致。 */
function orderStatus(status) {
  const map = {
    0: { text: '待支付', cls: 'tag-bad' },
    1: { text: '已支付', cls: 'tag-ok' },
    2: { text: '部分退款', cls: 'tag' },
    3: { text: '已退款', cls: 'tag-muted' },
    4: { text: '已取消', cls: 'tag-muted' }
  };
  return map[status] || { text: '未知', cls: 'tag-muted' };
}

/**
 * 预约状态 → 文案与标签色。
 * 注意 0 是「待确认」而不是「未知」——小程序下单的预约就是 0，
 * 写成 1 起始会让顾客看到一排「未知」。
 */
function appointStatus(status) {
  const map = {
    0: { text: '待确认', cls: 'tag' },
    1: { text: '已确认', cls: 'tag-ok' },
    2: { text: '已到店', cls: 'tag-ok' },
    3: { text: '已完成', cls: 'tag-muted' },
    4: { text: '已取消', cls: 'tag-muted' },
    5: { text: '爽约', cls: 'tag-bad' }
  };
  return map[status] || { text: '未知', cls: 'tag-muted' };
}

/** 卡类型 → 文案。 */
function cardType(type) {
  const map = { TIMES: '次卡', STORED: '储值卡', PACKAGE: '套餐卡' };
  return map[type] || '卡项';
}

/** 卡状态 → 文案与标签色。 */
function cardStatus(status) {
  const map = {
    1: { text: '生效中', cls: 'tag-ok' },
    2: { text: '已用完', cls: 'tag-muted' },
    3: { text: '已过期', cls: 'tag-muted' },
    4: { text: '已退款', cls: 'tag-muted' }
  };
  return map[status] || { text: '未知', cls: 'tag-muted' };
}

module.exports = {
  money,
  maskPhone,
  datetime,
  date,
  dayOffset,
  weekday,
  dayLabel,
  orderStatus,
  appointStatus,
  cardType,
  cardStatus
};
