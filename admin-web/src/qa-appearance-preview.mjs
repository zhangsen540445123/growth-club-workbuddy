// Representative fixtures only: the sandbox never requests real member data.
export const qaPreviewPhases = [
  ["open", "开放提问"],
  ["submitted", "本人已提交"],
  ["upcoming", "即将直播"],
  ["preparing", "正在整理"],
  ["published", "内容已更新"],
];
const cards = {
  open: [
    "开放中",
    "有什么想不明白的？",
    "带着你的真实困惑，我们一起聊聊。",
    "向强哥提问",
  ],
  submitted: [
    "已提交",
    "你的问题，已被收到。",
    "直播安排将在这里更新，强哥与你聊聊。",
    "查看我的提问",
  ],
  upcoming: [
    "即将开始",
    "今晚，我们聊聊。",
    "20:00 — 21:00 · 腾讯会议（按安排时间展示）",
    "复制入会信息",
  ],
  preparing: [
    "正在整理",
    "成长的启发，正在整理。",
    "回放、逐字稿和专属回答将分别发布。",
    "查看整理进展",
  ],
  published: [
    "回放已更新",
    "这一期的成长启发",
    "真实的困惑，值得被认真回应。",
    "回顾本期答疑",
  ],
};
export function memberQaPreview(phase = "open") {
  const [badge, title, description, button] = cards[phase] || cards.open;
  return `<article class="card qa-status"><div class="row between qa-status-heading"><b class="qa-status-label">本期成长答疑</b><span class="qa-tag">${badge}</span></div><div class="qa-edition">${new Date().getFullYear()} 年第 1 期 · 在行动中找到方向</div><div class="qa-hero-title">${title}</div><div class="qa-hero-description">${description}</div>${phase === "open" ? '<div class="qa-capacity"><span>已报名 6 / 10 人</span><span>周六 12:00 截止</span></div><div class="qa-progress"><span class="qa-progress-fill" style="width:60%"></span></div>' : ""}${phase === "submitted" ? '<div class="qa-personal">你的问题已被收到<div class="qa-question-summary">如何在工作和家庭之间找到自己的时间？</div></div>' : ""}${["published", "preparing"].includes(phase) ? '<div class="qa-material-state">回放' + (phase === "published" ? "已发布" : "整理中") + " · 逐字稿整理中</div>" : ""}<button class="qa-primary ${phase === "submitted" ? "qa-outline" : "primary"}">${button}</button></article><div class="tabs"><b>本周答疑</b><span>我的答疑</span><span>往期答疑</span></div><article class="card"><small>成长伙伴 · 公开提问</small><h3>如何在忙碌的工作中保持学习？</h3><p>专属回答整理中</p></article>`;
}
export function memberQaFormPreview() {
  return `<article class="card qa-sheet"><h2>向强哥提问</h2><small>用 SPAH 四步，把困惑说清楚</small><div class="qa-guidance">不必把问题写得很完美。真实地说出你的困惑，就是成长的开始。</div>${[
    [
      "S",
      "背景 Situation",
      "先说说你遇到了什么情境。",
      "工作和照顾孩子占据了大部分时间，晚上已经很累。",
    ],
    [
      "P",
      "问题 Problem",
      "你真正想解决的困惑是什么？",
      "我想推进自己的年度目标，总是坚持不下来，怎么办？",
    ],
    [
      "A",
      "尝试 Action",
      "已经做过哪些尝试，效果如何？",
      "试过早起，也做过计划，但过两天就放弃了。",
    ],
    [
      "H",
      "期待 Help",
      "希望从这次答疑中获得什么帮助？",
      "找到适合自己的行动节奏。",
    ],
  ]
    .map(
      ([letter, label, hint, value]) =>
        `<div class="qa-field"><div class="qa-field-label"><span class="qa-letter">${letter}</span><span>${label}</span>${letter === "A" ? '<span class="qa-optional">（选填）</span>' : ""}</div><small>${hint}</small><textarea>${value}</textarea></div>`,
    )
    .join(
      "",
    )}<label>可见范围</label><select><option>仅自己可见（隐私）</option></select><small>仅你和授权答疑团队可见，方便强哥为你解答。</small><button class="primary">提交问题</button></article>`;
}
export function adminQaPreview() {
  return `<section class="card"><div class="row between"><h2>成长答疑 · 按期管理</h2><button class="primary">新建答疑期</button></div><div class="row"><button class="primary">本期问题</button><button>直播与回放</button><button>逐字稿</button><button>专属回答</button></div><div class="formgrid"><label>本期标题<input value="在行动中找到方向"/></label><label>名额<input value="10"/></label><label>开放时间<input value="周五 09:00"/></label><label>截止时间<input value="周六 12:00"/></label></div><div class="row"><span class="tag">当前展示期</span><span class="tag">开放提问 · 6 / 10</span><button>导出内部问题汇总</button></div></section><section class="card"><small>成长伙伴 · 仅自己和团队可见</small><h2>如何在忙碌的工作中保持学习？</h2><label>人工整理的专属回答<textarea>从每天十分钟开始，为行动留一段固定时间。</textarea></label><div class="row"><button>保存草稿</button><button>审核通过</button><button class="primary">发布已审核内容</button></div></section>`;
}
