export function readingBarVisible(previous, lastY, y, atEnd) {
  if (atEnd || y <= 2) return true;
  if (y < lastY - 2) return true;
  if (y > lastY + 2) return false;
  return previous !== false;
}

/** Report transitions only; scroll pixels never cross the native bridge. */
export function observeReadingBar(root, notify, shell = false) {
  const win = root.ownerDocument.defaultView;
  let frame = 0, shown, last = win.scrollY;
  const measure = () => {
    frame = 0;
    const y = win.scrollY, rect = root.getBoundingClientRect();
    const end = shell ? root.ownerDocument.documentElement.scrollHeight - y <= win.innerHeight + 4 : rect.bottom <= win.innerHeight + 4;
    const next = readingBarVisible(shown, last, y, end);
    last = y;
    if (shown !== next) { shown = next; notify(next); }
  };
  const schedule = () => { if (!frame) frame = win.requestAnimationFrame(measure); };
  const observer = new ResizeObserver(schedule);
  observer.observe(root); win.addEventListener('scroll', schedule, { passive: true }); win.addEventListener('resize', schedule);
  measure();
  return () => { observer.disconnect(); win.removeEventListener('scroll', schedule); win.removeEventListener('resize', schedule); win.cancelAnimationFrame(frame); };
}
