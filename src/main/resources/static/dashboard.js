// Bar charts of the stats page, drawn from window.chartData that the template inlines
// ({days: [{date, likes, skips, autoSwipes, matches, drafts}], histogram: [ten counts]}); everything else on the page
// is rendered by the server.
(() => {
  'use strict';
  const data = window.chartData;
  const $ = (id) => document.getElementById(id);
  const fmt = new Intl.NumberFormat('ru-RU');

  function el(tag, attrs = {}, ...children) {
    const node = document.createElement(tag);
    for (const [k, v] of Object.entries(attrs)) {
      if (k === 'class') node.className = v; else if (k === 'text') node.textContent = v; else node.setAttribute(k, v);
    }
    for (const c of children) node.append(c);
    return node;
  }

  const SVG = 'http://www.w3.org/2000/svg';
  function svg(tag, attrs = {}) {
    const node = document.createElementNS(SVG, tag);
    for (const [k, v] of Object.entries(attrs)) node.setAttribute(k, v);
    return node;
  }

  /** Bar whose top corners are rounded (4px) and bottom sits square on the baseline. */
  function barPath(x, y, w, h, radius) {
    if (h <= 0) return '';
    const r = Math.min(radius, w / 2, h);
    return `M${x},${y + h}V${y + r}Q${x},${y} ${x + r},${y}H${x + w - r}Q${x + w},${y} ${x + w},${y + r}V${y + h}Z`;
  }

  /** Top of the axis: four equal whole-number steps (1, 2, 3, 5, 10, 15, 20, 25 ...) that cover v. */
  function niceMax(v) {
    const raw = Math.max(1, v) / 4;
    const p = Math.pow(10, Math.floor(Math.log10(raw)));
    const step = [1, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10].map((m) => m * p)
      .find((s) => s >= raw && Number.isInteger(s)) || 10 * p;
    return Math.max(4, step * 4);
  }

  // Charts are drawn at their container's real width so text stays at its true size; redraw on resize.
  const drawn = new Map();
  let resizeTimer;
  window.addEventListener('resize', () => {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(() => drawn.forEach((args) => barChart(...args)), 150);
  });

  /**
   * Bar chart with optional stacking. series: [{key, label, color}], rows: [{label, values:{key:n}, tip:[[label, value]]}].
   */
  function barChart(container, rows, series, opts = {}) {
    drawn.set(container, [container, rows, series, opts]);
    container.replaceChildren();
    const W = Math.max(240, Math.round(container.clientWidth) || 640);
    const H = opts.height || 220, left = 36, right = 8, top = 8, bottom = 24;
    const plotW = W - left - right, plotH = H - top - bottom;
    const totals = rows.map((r) => series.reduce((s, sr) => s + (r.values[sr.key] || 0), 0));
    const max = niceMax(Math.max(1, ...totals));
    const root = svg('svg', { viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': opts.label || '' });

    for (let i = 0; i <= 4; i++) {
      const y = top + plotH - (plotH * i) / 4;
      root.append(svg('line', { x1: left, x2: W - right, y1: y, y2: y, stroke: i === 0 ? 'var(--axis)' : 'var(--grid)', 'stroke-width': 1 }));
      const t = svg('text', { x: left - 6, y: y + 4, 'text-anchor': 'end', 'font-size': 11, fill: 'var(--muted)' });
      t.textContent = fmt.format((max * i) / 4);
      root.append(t);
    }

    const slot = plotW / Math.max(1, rows.length);
    const barW = Math.max(3, Math.min(28, slot * 0.6));
    // Room for a label every ~44px.
    const labelEvery = Math.max(1, Math.ceil(rows.length / Math.max(1, Math.floor(plotW / 44))));
    const tip = el('div', { class: 'tip' });

    rows.forEach((row, i) => {
      const x = left + slot * i + (slot - barW) / 2;
      let base = top + plotH;
      const visible = series.filter((s) => (row.values[s.key] || 0) > 0);
      visible.forEach((s, k) => {
        const h = (plotH * row.values[s.key]) / max;
        const isTop = k === visible.length - 1;
        // 2px surface gap between stacked segments
        const gap = k > 0 ? 2 : 0;
        const segH = Math.max(0, h - gap);
        const y = base - h;
        root.append(svg('path', { d: isTop ? barPath(x, y, barW, segH, 4) : `M${x},${y}h${barW}v${segH}h${-barW}Z`, fill: s.color }));
        base -= h;
      });
      // Every n-th label counted from the newest day, so "today" is always labelled and labels never collide.
      if ((rows.length - 1 - i) % labelEvery === 0) {
        const t = svg('text', { x: x + barW / 2, y: H - 6, 'text-anchor': 'middle', 'font-size': 11, fill: 'var(--muted)' });
        t.textContent = row.label;
        root.append(t);
      }
      // Hit target: the whole column, larger than the bar.
      const hit = svg('rect', { x: left + slot * i, y: top, width: slot, height: plotH, fill: 'transparent' });
      hit.addEventListener('mousemove', (e) => showTip(e, row));
      hit.addEventListener('mouseleave', () => { tip.style.display = 'none'; });
      root.append(hit);
    });

    function showTip(e, row) {
      tip.replaceChildren(el('b', { text: row.title || row.label }));
      for (const [label, value] of row.tip) tip.append(el('div', { text: label + ': ' + value }));
      tip.style.display = 'block';
      const box = container.getBoundingClientRect();
      let x = e.clientX - box.left + 12;
      if (x + tip.offsetWidth > box.width) x = e.clientX - box.left - tip.offsetWidth - 12;
      tip.style.left = Math.max(0, x) + 'px';
      tip.style.top = Math.max(0, e.clientY - box.top - tip.offsetHeight - 8) + 'px';
    }

    container.append(root, tip);
  }

  const shortDate = (iso) => { const [, m, d] = iso.split('-'); return `${+d}.${m}`; };
  const longDate = (iso) => new Date(iso + 'T12:00:00').toLocaleDateString('ru-RU', { weekday: 'short', day: 'numeric', month: 'long' });

  if (data) {
    barChart($('daily'), data.days.map((d) => ({
      label: shortDate(d.date), title: longDate(d.date), values: { likes: d.likes, skips: d.skips },
      tip: [['Лайки', d.likes], ['Пропуски', d.skips], ['Автосвайпы', d.autoSwipes], ['Пары', d.matches], ['Черновики', d.drafts]],
    })), [
      { key: 'likes', label: 'Лайки', color: 'var(--series-1)' },
      { key: 'skips', label: 'Пропуски', color: 'var(--series-2)' }], { label: 'Лайки и пропуски по дням' });
    barChart($('matches'), data.days.map((d) => ({
      label: shortDate(d.date), title: longDate(d.date), values: { m: d.matches }, tip: [['Пары', d.matches]],
    })), [{ key: 'm', label: 'Пары', color: 'var(--series-3)' }], { height: 140, label: 'Новые пары по дням' });
    barChart($('histogram'), data.histogram.map((n, i) => ({
      label: String(i * 10), title: `Оценка ${i * 10}–${i === 9 ? 100 : i * 10 + 9}`, values: { n }, tip: [['Анкет', n]],
    })), [{ key: 'n', label: 'Анкет', color: 'var(--series-1)' }], { height: 160, label: 'Распределение оценок' });
  }

  // A whole decision row opens its profile; the name inside it is the real link (keyboard, middle click).
  document.querySelectorAll('tr[data-href]').forEach((row) => row.addEventListener('click', (e) => {
    if (e.target.closest('a')) return;
    if (e.ctrlKey || e.metaKey) window.open(row.dataset.href); else location.href = row.dataset.href;
  }));

  // Fresh numbers once a minute while the page is in front and nothing is unfolded.
  setInterval(() => {
    if (document.visibilityState === 'visible' && !document.querySelector('details[open]')) location.reload();
  }, 60_000);
})();
