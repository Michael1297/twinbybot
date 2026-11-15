// A whole table row with data-href opens its page; the link inside it is the real one (keyboard, middle click).
// Used by the stats page and the profile search.
document.querySelectorAll('tr[data-href]').forEach((row) => row.addEventListener('click', (e) => {
  if (e.target.closest('a')) return;
  if (e.ctrlKey || e.metaKey) window.open(row.dataset.href); else location.href = row.dataset.href;
}));
