export function createPoller(run, canRun) {
  let timer, active = false, running = false, generation = 0, delay = 30000;
  function queue(version) {
    if (active && version === generation) timer = setTimeout(() => tick(version), delay);
  }
  async function tick(version) {
    if (!active || version !== generation) return;
    if (running || !canRun()) { queue(version); return; }
    running = true;
    try { await run(); delay = 30000; }
    catch { delay = Math.min(delay * 2, 300000); }
    finally { running = false; queue(version); }
  }
  return {
    start() { if (!active) { active = true; delay = 30000; queue(++generation); } },
    stop() { active = false; generation++; clearTimeout(timer); }
  };
}
