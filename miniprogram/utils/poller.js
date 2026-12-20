function createPoller(run, canRun, schedule, cancel) {
  schedule = schedule || setTimeout;
  cancel = cancel || clearTimeout;
  let timer, active = false, running = false, generation = 0, delay = 30000;
  function queue(version) {
    if (!active || version !== generation) return;
    timer = schedule(function () { tick(version); }, delay);
  }
  async function tick(version) {
    if (!active || version !== generation) return;
    if (running || !canRun()) { queue(version); return; }
    running = true;
    try { await run(); delay = 30000; }
    catch (_) { delay = Math.min(delay * 2, 300000); }
    finally { running = false; queue(version); }
  }
  return {
    start: function () { if (active) return; active = true; delay = 30000; queue(++generation); },
    stop: function () { active = false; generation++; cancel(timer); }
  };
}
module.exports = { createPoller };
