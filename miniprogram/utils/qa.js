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
  const replayReady = (r.materials || []).some((m) => m.kind === "replay");
  const transcriptReady = (r.materials || []).some(
    (m) => m.kind === "transcript",
  );
  return Object.assign({}, r, {
    phaseText: phases[r.phase] || "待安排",
    opensText: date(r.opensAt),
    closesText: date(r.closesAt),
    liveText: date(r.liveStartsAt),
    progress: Math.max(
      0,
      Math.min(
        100,
        ((Number(r.used) || 0) / Math.max(1, Number(r.capacity) || 1)) * 100,
      ),
    ),
    replayReady: replayReady,
    transcriptReady: transcriptReady,
    hero: hero(r, replayReady, transcriptReady),
  });
}
function hero(r, replayReady, transcriptReady) {
  const h = {
    title: "有什么想不明白的？",
    description: r.description || "带着你的真实困惑，我们一起聊聊。",
    badge: "开放中",
    icon: "chat",
    action: "round",
    button: "查看本期安排",
    showCapacity: false,
  };
  if (r.phase === "cancelled" || r.phase === "archived") {
    return Object.assign(h, {
      title:
        r.phase === "cancelled" ? "本期答疑已取消" : "留住这一期的成长启发",
      badge: phases[r.phase],
      description: r.cancelReason || r.description || "本期记录仍可查看。",
      button: "查看本期记录",
    });
  }
  if (r.phase === "upcoming" || r.phase === "live") {
    const today =
      String(r.serverTime || "").slice(0, 10) ===
      String(r.liveStartsAt || "").slice(0, 10);
    return Object.assign(h, {
      title:
        r.phase === "live"
          ? "现在，我们一起聊聊。"
          : today
            ? Number(String(r.liveStartsAt).slice(11, 13)) >= 18
              ? "今晚，我们聊聊。"
              : "今天，我们聊聊。"
            : "下一次，我们一起聊聊。",
      description:
        "直播时间：" +
        date(r.liveStartsAt) +
        (r.liveEndsAt ? " — " + date(r.liveEndsAt) : "") +
        "（北京时间，按安排时间展示）",
      badge: r.phase === "live" ? "直播时段" : "即将开始",
      icon: "people",
      action: r.meetingNumber || r.meetingUrl ? "meeting" : "round",
      button: r.meetingNumber || r.meetingUrl ? "复制入会信息" : "查看直播安排",
    });
  }
  if (r.phase === "published") {
    return Object.assign(h, {
      title: "这一期的成长启发",
      description:
        "真实的困惑，值得被认真回应。可查看已就绪资料及本人的回答进展。",
      badge: replayReady
        ? "回放已更新"
        : transcriptReady
          ? "逐字稿已更新"
          : r.myAnswerReady
            ? "你的回答已更新"
            : "答疑进展已更新",
      icon: "book",
      button: "回顾本期答疑",
    });
  }
  if (r.phase === "preparing")
    return Object.assign(h, {
      title: "成长的启发，正在整理。",
      description: "回放、逐字稿和专属回答将分别发布，准备好后会通知你。",
      badge: "正在整理",
      icon: "book",
      button: "查看整理进展",
    });
  if (r.submitted)
    return Object.assign(h, {
      title: "你的问题，已被收到。",
      description: r.liveStartsAt
        ? "直播安排：" + date(r.liveStartsAt) + "，强哥与你聊聊。"
        : "我们会认真阅读你的困惑，后续安排将在这里更新。",
      badge: "已提交",
      action: "mine",
      button: "查看我的提问",
    });
  if (r.phase === "scheduled")
    return Object.assign(h, {
      title: "为下一次成长，留个问题。",
      description: "开放时间：" + date(r.opensAt) + "（北京时间）",
      badge: "尚未开放",
    });
  if (r.phase === "full")
    return Object.assign(h, {
      title: "本期提问名额已满",
      description: "截止前如有会员撤回，将重新开放剩余名额。",
      badge: "名额已满",
      showCapacity: true,
    });
  if (r.phase === "closed")
    return Object.assign(h, {
      title: "本期问题已收集完成",
      description: "提问已截止，接下来一起期待强哥的解答。",
      badge: "提问已截止",
    });
  if (r.phase === "open")
    return Object.assign(h, {
      showCapacity: true,
      action: r.canSubmit ? "submit" : "round",
      button: r.canSubmit ? "向强哥提问" : "查看本期安排",
    });
  return Object.assign(h, {
    title: r.title || "本期成长答疑",
    badge: phases[r.phase] || "待安排",
  });
}
module.exports = { round: round, date: date };
