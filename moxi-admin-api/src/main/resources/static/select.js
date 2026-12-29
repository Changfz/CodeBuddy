/* 自绘下拉：原生 <select> 的候选列表由浏览器自己画，位置不受页面控制，
   展开时会直接压在下拉框上（"状态"那一栏被列表盖住，看不到自己选的是什么）。
   这里把原生 select 留在原位、只是藏起来，上面叠一个按钮 + 自绘面板；
   值的读写仍然走原生 select，所以页面里的 $('x').value、.value = ''、
   change 监听全都不用改，一处生效、16 个页面通用。

   用法：<script src="/select.js"></script>，无需改 HTML 里的 <select>。 */
(function () {
  'use strict';
  if (window.MOXI_SELECT) return;

  var pop = null, active = null, hi = -1;

  /* ---------- 样式：跟着各页已有的设计令牌走，不另起颜色 ---------- */
  var CSS = [
    '.sel-wrap{position:relative;display:grid;width:100%}',
    '.sel-wrap>select{grid-area:1/1;width:100%;visibility:hidden;pointer-events:none}',
    '.sel-btn{grid-area:1/1;display:flex;align-items:center;gap:8px;width:100%;height:100%;',
    'min-height:36px;padding:0 30px 0 11px;border:1px solid var(--hair-2);border-radius:var(--r);',
    'background:var(--surface);color:var(--ink);font-family:inherit;font-size:var(--fs-body);',
    'line-height:1.4;text-align:left;cursor:pointer;',
    'transition:border-color var(--dur) var(--ease),box-shadow var(--dur) var(--ease)}',
    '.sel-btn>span{flex:1 1 auto;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}',
    '.sel-btn>.sel-chev{flex:0 0 auto;width:12px;height:12px;fill:none;stroke:var(--muted);',
    'stroke-width:1.7;stroke-linecap:round;stroke-linejoin:round;',
    'transition:transform var(--dur) var(--ease)}',
    '.sel-btn:hover{border-color:var(--gold)}',
    '.sel-btn:focus-visible{outline:2px solid var(--accent);outline-offset:2px}',
    '.sel-btn[aria-expanded="true"]{border-color:var(--accent);box-shadow:0 0 0 3px rgba(180,85,47,.1)}',
    '.sel-btn[aria-expanded="true"]>.sel-chev{transform:rotate(180deg)}',
    '.sel-btn:disabled{color:var(--muted);background:var(--surface-2);cursor:not-allowed}',
    '.sel-btn:disabled>.sel-chev{stroke:#a9a096}',
    '.sel-pop{position:fixed;z-index:140;display:grid;gap:2px;padding:6px;overflow:auto;',
    'max-height:288px;overscroll-behavior:contain;background:var(--surface);',
    'border:1px solid var(--hair-2);border-radius:var(--r-md);box-shadow:var(--shadow-2)}',
    '.sel-pop[hidden]{display:none}',
    '.sel-opt{display:flex;align-items:center;gap:8px;width:100%;padding:9px 11px;border:0;',
    'border-radius:6px;background:none;color:var(--ink);font-family:inherit;font-size:var(--fs-body);',
    'line-height:1.4;text-align:left;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;cursor:pointer}',
    '.sel-opt.hi{background:var(--surface-2)}',
    '.sel-opt[aria-selected="true"]{color:var(--accent-deep);font-weight:600;background:var(--gold-soft)}',
    '.sel-opt[aria-selected="true"]::after{content:"✓";margin-left:auto;color:var(--accent);font-weight:700}',
    '.sel-opt:disabled{color:var(--muted);cursor:not-allowed}'
  ].join('');

  function injectCSS() {
    if (document.getElementById('moxiSelCSS')) return;
    var s = document.createElement('style');
    s.id = 'moxiSelCSS';
    s.textContent = CSS;
    document.head.appendChild(s);
  }

  var CHEV = '<svg class="sel-chev" viewBox="0 0 24 24" aria-hidden="true"><path d="M6 9l6 6 6-6"/></svg>';

  /* ---------- 面板 ---------- */
  function buildPop() {
    var el = document.createElement('div');
    el.className = 'sel-pop';
    el.id = 'moxiSelPop';
    el.hidden = true;
    el.setAttribute('role', 'listbox');
    el.addEventListener('mousedown', function (e) { e.preventDefault(); });
    el.addEventListener('click', function (e) {
      var opt = e.target.closest('.sel-opt');
      if (!opt || !active) return;
      e.stopPropagation();
      pick(+opt.dataset.idx);
    });
    document.body.appendChild(el);
    return el;
  }

  function place() {
    if (!active || pop.hidden) return;
    var r = active._btn.getBoundingClientRect();
    var w = pop.offsetWidth, h = pop.offsetHeight;
    var left = Math.max(8, Math.min(r.left, window.innerWidth - w - 8));
    var top = r.bottom + 6;
    if (top + h > window.innerHeight - 8) {
      var up = r.top - h - 6;
      top = up >= 8 ? up : Math.max(8, window.innerHeight - h - 8);
    }
    pop.style.left = left + 'px';
    pop.style.top = top + 'px';
  }

  function fill() {
    var sel = active;
    var opts = Array.prototype.slice.call(sel.options);
    pop.innerHTML = '';
    pop.style.minWidth = Math.max(sel._btn.offsetWidth, 132) + 'px';
    opts.forEach(function (o, i) {
      var b = document.createElement('button');
      b.type = 'button';
      b.className = 'sel-opt';
      b.setAttribute('role', 'option');
      b.dataset.idx = i;
      b.textContent = o.textContent;
      b.disabled = o.disabled;
      if (i === sel.selectedIndex) b.setAttribute('aria-selected', 'true');
      pop.appendChild(b);
    });
    hi = sel.selectedIndex >= 0 ? sel.selectedIndex : 0;
    mark();
  }

  function mark() {
    var items = pop.children;
    for (var i = 0; i < items.length; i++) items[i].classList.toggle('hi', i === hi);
    if (items[hi] && items[hi].scrollIntoView) {
      var el = items[hi];
      var top = el.offsetTop, bot = top + el.offsetHeight;
      if (top < pop.scrollTop) pop.scrollTop = top - 6;
      else if (bot > pop.scrollTop + pop.clientHeight) pop.scrollTop = bot - pop.clientHeight + 6;
    }
  }

  function open(sel) {
    if (sel.disabled) return;
    if (active && active !== sel) close();
    active = sel;
    if (!pop) pop = buildPop();
    fill();
    pop.hidden = false;
    sel._btn.setAttribute('aria-expanded', 'true');
    place();
  }

  function close(focusBack) {
    if (!active) return;
    var btn = active._btn;
    active._btn.setAttribute('aria-expanded', 'false');
    if (pop) pop.hidden = true;
    active = null;
    hi = -1;
    if (focusBack) btn.focus();
  }

  function pick(i) {
    var sel = active;
    if (!sel || i < 0 || i >= sel.options.length) return;
    if (sel.options[i].disabled) return;
    sel.selectedIndex = i;          // 走原生属性，value 与 selectedIndex 同步
    sync(sel);
    sel.dispatchEvent(new Event('input', { bubbles: true }));
    sel.dispatchEvent(new Event('change', { bubbles: true }));
    close(true);
  }

  /* 关闭时按钮上的文字要和 select 的真实值一致：程序里直接赋 .value 也能跟上 */
  function sync(sel) {
    var o = sel.options[sel.selectedIndex];
    var label = o ? o.textContent : '';
    var btn = sel._btn;
    btn.querySelector('span').textContent = label || '请选择';
    btn.disabled = !!sel.disabled;
  }

  /* ---------- 增强 ---------- */
  function enhance(sel) {
    if (sel._btn || sel.multiple || sel.dataset.native === '') return;
    if (sel.getAttribute('size') > 1) return;

    var wrap = document.createElement('span');
    wrap.className = 'sel-wrap';
    sel.parentNode.insertBefore(wrap, sel);
    wrap.appendChild(sel);

    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'sel-btn';
    btn.setAttribute('aria-haspopup', 'listbox');
    btn.setAttribute('aria-expanded', 'false');
    if (sel.id) btn.setAttribute('aria-label', labelOf(sel) || sel.id);
    btn.innerHTML = '<span></span>' + CHEV;
    wrap.appendChild(btn);

    sel._btn = btn;
    sel.setAttribute('tabindex', '-1');
    sel.setAttribute('aria-hidden', 'true');
    sync(sel);

    btn.addEventListener('click', function (e) {
      e.stopPropagation();
      if (active === sel) close(true); else open(sel);
    });
    btn.addEventListener('keydown', function (e) {
      if (active !== sel) {
        if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          open(sel);
        }
        return;
      }
      var n = sel.options.length;
      if (e.key === 'Escape') { e.preventDefault(); close(true); }
      else if (e.key === 'ArrowDown') { e.preventDefault(); hi = Math.min(n - 1, hi + 1); mark(); }
      else if (e.key === 'ArrowUp') { e.preventDefault(); hi = Math.max(0, hi - 1); mark(); }
      else if (e.key === 'Home') { e.preventDefault(); hi = 0; mark(); }
      else if (e.key === 'End') { e.preventDefault(); hi = n - 1; mark(); }
      else if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); pick(hi); }
      else if (e.key === 'Tab') { close(); }
    });

    // 程序里 sel.value = 'x' 不触发任何事件，靠实例上的访问器把按钮文字同步过来
    var d = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value');
    if (d && d.get && d.set) {
      Object.defineProperty(sel, 'value', {
        configurable: true,
        get: function () { return d.get.call(sel); },
        set: function (v) { d.set.call(sel, v); sync(sel); }
      });
    }
    var dsi = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'selectedIndex');
    if (dsi && dsi.get && dsi.set) {
      Object.defineProperty(sel, 'selectedIndex', {
        configurable: true,
        get: function () { return dsi.get.call(sel); },
        set: function (v) { dsi.set.call(sel, v); sync(sel); }
      });
    }

    // 选项是接口回来后才填的，改动后按钮文字与禁用态要跟上
    if (window.MutationObserver) {
      new MutationObserver(function () { sync(sel); if (active === sel) { fill(); place(); } })
        .observe(sel, { childList: true, subtree: true, attributes: true, attributeFilter: ['disabled'] });
    }
  }

  function labelOf(sel) {
    var l = sel.closest('label');
    var s = l && l.querySelector('span');
    return s ? s.textContent.trim() : '';
  }

  function init() {
    injectCSS();
    Array.prototype.forEach.call(document.querySelectorAll('select'), enhance);

    /* 不少页面的弹窗是点开时才拼字符串插进 DOM 的（员工账号、充值规则、会员等级…），
       初始化那一刻 <select> 还不存在，所以要盯着后续新增的节点补一遍增强。 */
    if (window.MutationObserver) {
      new MutationObserver(function (records) {
        for (var i = 0; i < records.length; i++) {
          var added = records[i].addedNodes;
          for (var j = 0; j < added.length; j++) {
            var n = added[j];
            if (n.nodeType !== 1) continue;
            if (n.tagName === 'SELECT') enhance(n);
            else if (n.querySelectorAll) Array.prototype.forEach.call(n.querySelectorAll('select'), enhance);
          }
        }
      }).observe(document.body, { childList: true, subtree: true });
    }

    document.addEventListener('click', function (e) {
      if (pop && !pop.hidden && !pop.contains(e.target) && !e.target.closest('.sel-btn')) close();
      // 点 <label> 上的标题文字时，浏览器只会去激活那个被藏起来的 select，什么都不发生；
      // 这里改成打开自绘面板
      var lab = e.target.closest('label');
      if (lab && !e.target.closest('.sel-btn')) {
        var s = lab.querySelector('select');
        if (s && s._btn && !s.disabled) { e.preventDefault(); s._btn.click(); }
      }
    });
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && pop && !pop.hidden) close(true);
    });
    window.addEventListener('resize', place);
    window.addEventListener('scroll', function () { if (pop && !pop.hidden) place(); }, true);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();

  window.MOXI_SELECT = { enhance: enhance, close: close };
})();
