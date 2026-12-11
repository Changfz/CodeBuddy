/* 日期区间选择器：点触发器弹出日历，左侧六个快捷区间。
   逻辑照搬原型 prototypes/admin/index.html 的 date range picker，
   改成零依赖、可多页复用，值通过 data-start / data-end 暴露给页面。

   用法：
     <link rel="stylesheet" href="/daterange.css">
     <button type="button" class="daterange" aria-label="选择日期区间"
             aria-haspopup="dialog" aria-expanded="false">
       <svg class="dr-cal" viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="5" width="18" height="16" rx="2"/><path d="M8 3v4M16 3v4M3 10h18"/></svg>
       <span class="dr-start">开始日期</span><span class="dr-dash">—</span><span class="dr-end">结束日期</span>
       <svg class="dr-chevron" viewBox="0 0 24 24" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>
     </button>
     <script src="/daterange.js"></script>
   读值：btn.dataset.start / btn.dataset.end（yyyy-MM-dd，未选为空）
   清值：MoxiDateRange.clear(btn) */
(function () {
  'use strict';

  var pop = null;
  var grid, title, summary;
  var active = null, start = null, end = null, view = null, picking = 'start', curPreset = null;

  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function key(d) { return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  function short(d) { return pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  function parseDay(s) {
    var p = String(s).split('-');
    return new Date(+p[0], +p[1] - 1, +p[2]);
  }
  function startOfMonth(d) { return new Date(d.getFullYear(), d.getMonth(), 1); }
  function addDays(d, n) {
    var x = new Date(d.getFullYear(), d.getMonth(), d.getDate());
    x.setDate(x.getDate() + n);
    return x;
  }
  function today() {
    var n = new Date();
    return new Date(n.getFullYear(), n.getMonth(), n.getDate());
  }

  function buildPop() {
    var el = document.createElement('div');
    el.className = 'dr-pop';
    el.id = 'drPop';
    el.hidden = true;
    el.setAttribute('role', 'dialog');
    el.setAttribute('aria-modal', 'false');
    el.setAttribute('aria-label', '选择日期区间');
    el.innerHTML =
      '<div class="dr-presets">' +
        '<button type="button" data-preset="today">今天</button>' +
        '<button type="button" data-preset="yesterday">昨天</button>' +
        '<button type="button" data-preset="week">近 7 天</button>' +
        '<button type="button" data-preset="month">近 30 天</button>' +
        '<button type="button" data-preset="thisMonth">本月</button>' +
        '<button type="button" data-preset="lastMonth">上月</button>' +
      '</div>' +
      '<div class="dr-main">' +
        '<div class="dr-head">' +
          '<span class="dr-title" aria-live="polite"></span>' +
          '<div class="dr-nav">' +
            '<button type="button" class="dr-prev" aria-label="上个月">‹</button>' +
            '<button type="button" class="dr-next" aria-label="下个月">›</button>' +
          '</div>' +
        '</div>' +
        '<div class="dr-week"><span>一</span><span>二</span><span>三</span><span>四</span><span>五</span><span>六</span><span>日</span></div>' +
        '<div class="dr-grid"></div>' +
        '<div class="dr-foot">' +
          '<span class="dr-summary"></span>' +
          '<div class="dr-actions">' +
            '<button type="button" class="btn quiet dr-clear">清空</button>' +
            '<button type="button" class="btn dr-ok">确定</button>' +
          '</div>' +
        '</div>' +
      '</div>';
    document.body.appendChild(el);
    return el;
  }

  function render() {
    var y = view.getFullYear(), m = view.getMonth();
    title.textContent = y + ' 年 ' + (m + 1) + ' 月';
    var first = new Date(y, m, 1);
    var lead = (first.getDay() + 6) % 7;
    var days = new Date(y, m + 1, 0).getDate();
    var html = '';
    var t = today();
    var s = start ? key(start) : null, e = end ? key(end) : null;
    for (var i = 0; i < lead; i++) html += '<span></span>';
    for (var d = 1; d <= days; d++) {
      var cur = new Date(y, m, d), k = key(cur), cls = 'dr-day';
      if (k === key(t)) cls += ' today';
      if (s && e && k >= s && k <= e) cls += ' in-range';
      if (s && k === s) cls += ' range-start';
      if (e && k === e) cls += ' range-end';
      html += '<button type="button" class="' + cls + '" data-date="' + k + '">' + d + '</button>';
    }
    grid.innerHTML = html;
    if (start && end) {
      summary.textContent = short(start) + ' 至 ' + short(end) + ' · 共 ' +
        (Math.round((end - start) / 86400000) + 1) + ' 天';
    } else if (start) {
      summary.textContent = short(start) + ' 起 · 请选择结束日期';
    } else {
      summary.textContent = '请选择日期区间';
    }
    var btns = pop.querySelectorAll('.dr-presets button');
    for (var j = 0; j < btns.length; j++) {
      btns[j].classList.toggle('active', btns[j].getAttribute('data-preset') === curPreset);
    }
  }

  function position() {
    if (!active) return;
    var r = active.getBoundingClientRect();
    var w = pop.offsetWidth, h = pop.offsetHeight;
    var left = Math.min(r.left, window.innerWidth - w - 12);
    left = Math.max(12, left);
    var top = r.bottom + 8;
    if (top + h > window.innerHeight - 8) top = Math.max(8, r.top - h - 8);
    pop.style.left = left + 'px';
    pop.style.top = top + 'px';
  }

  function open(btn) {
    if (active && active !== btn) close();
    active = btn;
    start = btn.dataset.start ? parseDay(btn.dataset.start) : null;
    end = btn.dataset.end ? parseDay(btn.dataset.end) : null;
    picking = (start && end) ? 'start' : (start ? 'end' : 'start');
    curPreset = null;
    view = startOfMonth(start || today());
    btn.classList.add('is-open');
    btn.setAttribute('aria-expanded', 'true');
    pop.hidden = false;
    render();
    position();
    var f = pop.querySelector('.dr-day[data-date="' + key(start || today()) + '"]');
    if (f) f.focus();
  }

  function close() {
    var trigger = active;
    if (trigger) {
      trigger.classList.remove('is-open');
      trigger.setAttribute('aria-expanded', 'false');
    }
    pop.hidden = true;
    active = null;
    if (trigger) setTimeout(function () { if (!active) trigger.focus(); }, 0);
  }

  function apply() {
    if (!active) return;
    active.querySelector('.dr-start').textContent = start ? key(start) : '开始日期';
    active.querySelector('.dr-end').textContent = end ? key(end) : '结束日期';
    active.classList.toggle('has-value', !!(start && end));
    if (start) active.dataset.start = key(start); else delete active.dataset.start;
    if (end) active.dataset.end = key(end); else delete active.dataset.end;
    active.dispatchEvent(new CustomEvent('dr:change', {
      bubbles: true,
      detail: { start: active.dataset.start || '', end: active.dataset.end || '' }
    }));
  }

  function clear(btn) {
    if (btn) {
      delete btn.dataset.start;
      delete btn.dataset.end;
      btn.classList.remove('has-value');
      var s = btn.querySelector('.dr-start'), e = btn.querySelector('.dr-end');
      if (s) s.textContent = '开始日期';
      if (e) e.textContent = '结束日期';
      btn.dispatchEvent(new CustomEvent('dr:change', { bubbles: true, detail: { start: '', end: '' } }));
    }
    start = null; end = null; picking = 'start'; curPreset = null;
    if (view) { view = startOfMonth(today()); }
    if (pop && !pop.hidden) { apply(); render(); }
  }

  function init() {
    pop = buildPop();
    grid = pop.querySelector('.dr-grid');
    title = pop.querySelector('.dr-title');
    summary = pop.querySelector('.dr-summary');

    var triggers = document.querySelectorAll('.daterange');
    for (var i = 0; i < triggers.length; i++) {
      (function (btn) {
        btn.addEventListener('click', function (e) {
          e.stopPropagation();
          if (active === btn) { close(); return; }
          open(btn);
        });
      })(triggers[i]);
    }

    pop.addEventListener('click', function (e) { e.stopPropagation(); });

    grid.addEventListener('click', function (e) {
      var cell = e.target.closest('.dr-day');
      if (!cell || !active) return;
      var d = parseDay(cell.getAttribute('data-date'));
      curPreset = null;
      if (picking === 'start' || !start || (start && end) || d < start) {
        start = d; end = null; picking = 'end';
      } else {
        end = d; picking = 'done';
      }
      render();
    });

    pop.querySelector('.dr-prev').addEventListener('click', function () {
      view = new Date(view.getFullYear(), view.getMonth() - 1, 1); render();
    });
    pop.querySelector('.dr-next').addEventListener('click', function () {
      view = new Date(view.getFullYear(), view.getMonth() + 1, 1); render();
    });

    pop.querySelector('.dr-presets').addEventListener('click', function (e) {
      var b = e.target.closest('button[data-preset]');
      if (!b || !active) return;
      var t = today(), k = b.getAttribute('data-preset'), s, en;
      if (k === 'today') { s = t; en = t; }
      else if (k === 'yesterday') { s = addDays(t, -1); en = s; }
      else if (k === 'week') { s = addDays(t, -6); en = t; }
      else if (k === 'month') { s = addDays(t, -29); en = t; }
      else if (k === 'thisMonth') { s = startOfMonth(t); en = t; }
      else { s = new Date(t.getFullYear(), t.getMonth() - 1, 1); en = new Date(t.getFullYear(), t.getMonth(), 0); }
      start = s; end = en; picking = 'done'; view = startOfMonth(s); curPreset = k;
      render();
    });

    pop.querySelector('.dr-clear').addEventListener('click', function () {
      if (!active) return;
      clear(active);
    });
    pop.querySelector('.dr-ok').addEventListener('click', function () {
      apply();
      close();
    });

    document.addEventListener('click', function (e) {
      if (pop.hidden) return;
      if (pop.contains(e.target) || e.target.closest('.daterange')) return;
      close();
    });
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && !pop.hidden) close();
    });
    window.addEventListener('resize', function () { if (!pop.hidden) position(); });
    window.addEventListener('scroll', function () { if (!pop.hidden) position(); }, true);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }

  window.MoxiDateRange = {
    clear: clear,
    set: function (btn, s, e) {
      if (!btn) return;
      if (s) btn.dataset.start = s; else delete btn.dataset.start;
      if (e) btn.dataset.end = e; else delete btn.dataset.end;
      btn.classList.toggle('has-value', !!(s && e));
      var a = btn.querySelector('.dr-start'), b = btn.querySelector('.dr-end');
      if (a) a.textContent = s || '开始日期';
      if (b) b.textContent = e || '结束日期';
    },
    get: function (btn) {
      return { start: (btn && btn.dataset.start) || '', end: (btn && btn.dataset.end) || '' };
    }
  };
})();
