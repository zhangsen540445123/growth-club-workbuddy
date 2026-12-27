const phases = {
  scheduled: "尚未开放",
  open: "开放向强哥提问",
  full: "名额已满",
  closed: "提问已截止",
  upcoming: "即将直播",
  live: "直播进行中（按安排时间）",
  preparing: "正在整理",
  published: "答疑内容已更新",
  cancelled: "本期已取消",
  archived: "已归档",
};
function date(v) {
  return v ? String(v).replace("T", " ").slice(0, 16) : "待安排";
}
function round(r) {
  if (!r) return null;
  return Object.assign({}, r, {
    phaseText: phases[r.phase] || "待安排",
    opensText: date(r.opensAt),
    closesText: date(r.closesAt),
    liveText: date(r.liveStartsAt),
    progress: Math.min(100, (r.used / Math.max(1, r.capacity)) * 100),
    replayReady: (r.materials || []).some((m) => m.kind === "replay"),
    transcriptReady: (r.materials || []).some((m) => m.kind === "transcript"),
  });
}
module.exports = { round: round, date: date };
