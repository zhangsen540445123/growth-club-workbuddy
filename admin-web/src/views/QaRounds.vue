<template>
  <div class="qa-admin">
    <div class="card row between">
      <div>
        <h2>成长答疑</h2>
        <small>按期收集，审核发布</small>
      </div>
      <button class="primary" @click="editRound()">＋ 新建答疑期</button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <div class="card row">
      <select v-model="selected" @change="loadDetail">
        <option :value="0">历史未分期</option>
        <option v-for="r in rounds" :key="r.id" :value="r.id">
          {{ r.title }}{{ r.isCurrent ? "（当前展示）" : "" }}
        </option></select
      ><button @click="load">刷新</button
      ><button v-if="round" @click="editRound(round)">期次设置</button>
    </div>
    <div v-if="round" class="card">
      <div class="row between">
        <h2>{{ round.title }}</h2>
        <span class="tag">{{ phases[round.phase] }}</span>
      </div>
      <p>{{ round.description }}</p>
      <p class="muted">
        已提交 {{ round.used }} / {{ round.capacity }} ·
        {{ date(round.opensAt) }} 开放 · {{ date(round.closesAt) }} 截止
      </p>
      <p v-if="round.liveStartsAt">直播 {{ date(round.liveStartsAt) }}</p>
      <div class="row">
        <button @click="download(false)">导出问题汇总</button
        ><button @click="download(true)">导出内部归档</button>
      </div>
    </div>
    <div class="tabs">
      <button
        v-for="t in tabs"
        :key="t"
        :class="{ active: tab === t }"
        @click="tab = t"
      >
        {{ t }}
      </button>
    </div>
    <template v-if="tab === '问题' || tab === '专属回答'">
      <div class="card row">
        <input v-model="query" placeholder="搜索问题或会员" /><select
          v-model="scope"
        >
          <option>全部</option>
          <option>公开</option>
          <option>隐私</option>
          <option>待整理</option>
          <option>已回答</option>
          <option>已撤回</option>
        </select>
      </div>
      <div v-for="q in visible" :key="q.id" class="card">
        <div class="row between">
          <small
            >{{ q.name }} ·
            {{
              q.public ? "大家都可以见（公开）" : "仅自己可见（隐私）"
            }}</small
          ><span class="tag">{{ q.status }}</span>
        </div>
        <h3>{{ q.summary }}</h3>
        <template v-if="q.situation"
          ><p><b>S · 背景</b>{{ q.situation }}</p>
          <p><b>P · 问题</b>{{ q.problem }}</p>
          <p><b>A · 尝试</b>{{ q.actionText || "未填写" }}</p>
          <p><b>H · 期待</b>{{ q.helpText }}</p></template
        >
        <p v-else>{{ q.body }}</p>
        <small
          >反馈：对我有启发 {{ q.feedback?.inspired ? 1 : 0 }} · 我想试一试
          {{ q.feedback?.tryIt ? 1 : 0 }}</small
        >
        <div class="row actions" v-if="!q.withdrawn">
          <button class="primary" @click="editAnswer(q)">整理专属回答</button
          ><template v-if="round"
            ><button @click="organize(q, '已入选')">选入讲解</button
            ><button @click="organize(q, '暂缓')">暂缓</button
            ><button @click="organize(q, '待筛选')">待筛选</button
            ><label class="order"
              >顺序<input
                type="number"
                v-model.number="q.sortOrder"
                @change="organize(q, q.status)" /></label
          ></template>
        </div>
        <div v-for="a in q.answers" :key="a.id" class="material">
          <div class="row between">
            <b>回答 v{{ a.revision }} · {{ states[a.state] }}</b
            ><label v-if="a.state === 'reviewed'"
              ><input
                type="checkbox"
                v-model="checked"
                :value="a.id"
              />选择发布</label
            >
          </div>
          <p>{{ a.payload.text }}</p>
          <small v-if="a.payload.sourceExcerpt"
            >引用：{{ a.payload.sourceExcerpt }}</small
          >
          <div class="row actions">
            <button v-if="a.state === 'draft'" @click="review(a)">
              审核通过</button
            ><button
              v-if="a.state === 'reviewed'"
              class="primary"
              @click="publish([a.id])"
            >
              发布回答</button
            ><button v-if="a.state === 'published'" @click="unpublish(a)">
              撤下回答</button
            ><button @click="editAnswer(q, a)">编辑新版本</button>
          </div>
        </div>
        <details v-if="q.replies?.length">
          <summary>同伴经验与历史回应（{{ q.replies.length }}）</summary>
          <p v-for="a in q.replies" :key="a.id">{{ a.name }}：{{ a.body }}</p>
        </details>
      </div>
      <div v-if="!visible.length" class="card">暂无相关问题</div>
      <button v-if="hasMore" @click="loadQuestions(questionPage + 1)">
        加载更多问题
      </button>
      <p class="muted">
        本期反馈：对我有启发 {{ feedbackTotals.inspired || 0 }} · 我想试一试
        {{ feedbackTotals.tryIt || 0 }}
      </p></template
    >
    <template v-else-if="round"
      ><div class="card row">
        <button
          class="primary"
          @click="newMaterial(tab === '直播与回放' ? 'replay' : 'internal')"
        >
          {{ tab === "直播与回放" ? "添加回放" : "上传内部逐字稿" }}</button
        ><button v-if="tab === '逐字稿'" @click="newMaterial('transcript')">
          编辑会员公开逐字稿
        </button>
      </div>
      <div v-for="m in shownMaterials" :key="m.id" class="card">
        <div class="row between">
          <h3>{{ kinds[m.kind] }} v{{ m.revision }}</h3>
          <span class="tag">{{ states[m.state] }}</span>
        </div>
        <button @click="previewMaterial(m)">查看内容</button>
        <div class="row actions">
          <label v-if="m.state === 'reviewed' && m.kind !== 'internal'"
            ><input
              type="checkbox"
              v-model="checked"
              :value="m.id"
            />选择发布</label
          ><button
            v-if="m.state === 'draft' && m.kind !== 'internal'"
            @click="review(m)"
          >
            隐私检查并审核</button
          ><button
            v-if="m.state === 'reviewed' && m.kind !== 'internal'"
            class="primary"
            @click="publish([m.id])"
          >
            发布</button
          ><button v-if="m.state === 'published'" @click="unpublish(m)">
            撤下</button
          ><button @click="newMaterial(m.kind, m)">编辑新版本</button>
        </div>
      </div></template
    >
    <div v-else class="card">历史未分期问题没有直播与公共资料。</div>
    <div v-if="checked.length" class="card publish">
      <span>已选 {{ checked.length }} 项</span
      ><button class="primary" :disabled="busy" @click="publish(checked)">
        发布选中的已审核内容
      </button>
    </div>
    <div
      v-if="editing"
      class="drawer-mask"
      @click.self="!busy && (editing = null)"
    >
      <form class="drawer qa-drawer" @submit.prevent="saveRound">
        <div class="row between">
          <h2>{{ editing.id ? "期次设置" : "新建答疑期" }}</h2>
          <button type="button" @click="editing = null">关闭</button>
        </div>
        <div class="grid">
          <label
            >年份<input
              required
              type="number"
              min="2000"
              max="2200"
              v-model.number="editing.year" /></label
          ><label
            >期号<input
              required
              type="number"
              min="1"
              v-model.number="editing.issue"
          /></label>
        </div>
        <label
          >标题<input required maxlength="255" v-model="editing.title" /></label
        ><label
          >说明<textarea maxlength="5000" v-model="editing.description" />
        </label>
        <div class="grid">
          <label v-for="f in times" :key="f[0]"
            >{{ f[1] }}（北京时间）<input
              :required="f[2]"
              type="datetime-local"
              v-model="editing[f[0]]"
          /></label>
        </div>
        <label
          >名额<input
            required
            type="number"
            min="1"
            max="10000"
            v-model.number="editing.capacity" /></label
        ><label
          >腾讯会议链接<input
            type="url"
            v-model="editing.meetingUrl"
            placeholder="https://..." /></label
        ><label
          >会议号<input maxlength="128" v-model="editing.meetingNumber"
        /></label>
        <div class="options">
          <label v-for="f in flags" :key="f[0]"
            ><input type="checkbox" v-model="editing[f[0]]" />{{ f[1] }}</label
          >
        </div>
        <label v-if="editing.cancelled"
          >取消说明<textarea required v-model="editing.cancelReason" />
        </label>
        <p v-if="drawerError" class="error" role="alert">{{ drawerError }}</p>
        <button class="primary" :disabled="busy">保存设置</button>
      </form>
    </div>
    <div v-if="draft" class="drawer-mask" @click.self="!busy && (draft = null)">
      <form class="drawer qa-drawer" @submit.prevent="saveMaterial">
        <div class="row between">
          <h2>{{ kinds[draft.kind] }} · 新版本</h2>
          <button type="button" :disabled="busy" @click="draft = null">关闭</button>
        </div>
        <CourseVideo
          v-if="draft.kind === 'replay'"
          v-model="video"
          base-path="/admin/qa/media"
          label="答疑回放"
        /><template v-else
          ><label v-if="draft.kind !== 'answer'"
            >导入 TXT / Markdown / DOCX<input
              type="file"
              accept=".txt,.md,.markdown,.docx"
              @change="importFile" /></label
          ><label
            >正文<textarea
              required
              :maxlength="draft.kind === 'answer' ? 50000 : 500000"
              class="editor"
              v-model="draft.text"
            /></label
          ><template v-if="draft.kind === 'answer'"
            ><label
              >引用逐字稿片段<textarea
                maxlength="10000"
                v-model="draft.sourceExcerpt"
              /></label
            ><label
              >回放时间点（秒）<input
                type="number"
                min="0"
                v-model.number="draft.videoSeconds" /></label></template
        ></template>
        <p>保存后为草稿，不会立即改变会员看到的内容。</p>
        <p v-if="drawerError" class="error" role="alert">{{ drawerError }}</p>
        <button class="primary" :disabled="busy">保存草稿</button>
      </form>
    </div>
    <div v-if="reviewing" class="drawer-mask">
      <div class="drawer qa-drawer">
        <h2>审核 {{ kinds[reviewing.kind] }}</h2>
        <CourseVideo
          v-if="reviewing.kind === 'replay'"
          :key="reviewing.id"
          :model-value="reviewing.payload"
          base-path="/admin/qa/media"
          label="审核回放预览"
          :preview-only="true"
        />
        <div v-else class="review-content">
          <p>{{ reviewing.payload.text }}</p>
          <blockquote v-if="reviewing.payload.sourceExcerpt">
            {{ reviewing.payload.sourceExcerpt }}
          </blockquote>
        </div>
        <p>请确认内容准确、与本期问题对应，并检查隐私。</p>
        <label class="check"
          ><input
            type="checkbox"
            v-model="privacyChecked"
          />已确认内容准确，公开资料不含未授权的私密问题或个人信息</label
        >
        <div class="row actions">
          <button @click="reviewing = null">返回检查</button
          ><button
            class="primary"
            :disabled="!privacyChecked || busy"
            v-if="
              ['draft', 'reviewed'].includes(reviewing.state) &&
              reviewing.kind !== 'internal'
            "
            @click="finishReview"
          >
            审核通过
          </button>
        </div>
        <p v-if="drawerError" class="error">{{ drawerError }}</p>
      </div>
    </div>
  </div>
</template>
<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from "vue";
import { useRoute } from "vue-router";
import api from "../api";
import CourseVideo from "../components/CourseVideo.vue";
const route = useRoute();
let loadTurn = 0,
  detailTurn = 0,
  questionTurn = 0,
  searchTimer;
const props = defineProps({ state: Object, viewYear: Number });
const rounds = ref([]),
  round = ref(null),
  questions = ref([]),
  selected = ref(0),
  questionPage = ref(1),
  hasMore = ref(false),
  feedbackTotals = ref({}),
  tab = ref("问题"),
  scope = ref(route.query.scope === "待回答" ? "待整理" : "全部"),
  query = ref(""),
  error = ref(""),
  drawerError = ref(""),
  editing = ref(null),
  draft = ref(null),
  video = ref({ sourceType: "EXTERNAL", url: "", mediaAssetId: null }),
  reviewing = ref(null),
  privacyChecked = ref(false),
  checked = ref([]),
  busy = ref(false);
const tabs = ["问题", "直播与回放", "逐字稿", "专属回答"],
  times = [
    ["opensAt", "开放时间", true],
    ["closesAt", "截止时间", true],
    ["liveStartsAt", "直播开始", false],
    ["liveEndsAt", "直播结束", false],
  ],
  flags = [
    ["enabled", "启用，允许会员查看"],
    ["isCurrent", "设为当前展示期"],
    ["closed", "提前结束收集"],
    ["archived", "归档"],
    ["cancelled", "取消本期"],
  ];
const phases = {
    scheduled: "尚未开放",
    open: "开放提问",
    full: "名额已满",
    closed: "已截止",
    upcoming: "即将直播",
    live: "直播进行中（按安排时间）",
    preparing: "正在整理",
    published: "内容已发布",
    cancelled: "本期取消",
    archived: "已归档",
  },
  kinds = {
    internal: "内部逐字稿",
    transcript: "会员公开逐字稿",
    replay: "视频回放",
    answer: "专属回答",
  },
  states = {
    draft: "草稿",
    reviewed: "已审核",
    published: "已发布",
    superseded: "旧版本",
    withdrawn: "已撤下",
  };
const visible = computed(() =>
  questions.value.filter(
    (q) =>
      (!query.value ||
        [q.name, q.summary, q.body].join(" ").includes(query.value)) &&
      (scope.value === "全部" ||
        (scope.value === "公开" && q.public) ||
        (scope.value === "隐私" && !q.public) ||
        (scope.value === "待整理" && !q.answerReady && !q.withdrawn) ||
        (scope.value === "已回答" && q.answerReady) ||
        (scope.value === "已撤回" && q.withdrawn)),
  ),
);
const shownMaterials = computed(() =>
  (round.value?.materials || []).filter((m) =>
    tab.value === "直播与回放"
      ? m.kind === "replay"
      : ["internal", "transcript"].includes(m.kind),
  ),
);
const date = (v) => (v ? String(v).replace("T", " ").slice(0, 16) : "未安排");
async function load() {
  const turn = ++loadTurn;
  error.value = "";
  try {
    const rows = await api.get("/admin/qa/rounds", {
      params: { year: props.viewYear },
    });
    if (turn !== loadTurn) return;
    rounds.value = rows;
    if (!rows.some((r) => r.id === selected.value))
      selected.value = rows.find((r) => r.isCurrent)?.id || rows[0]?.id || 0;
    await loadDetail();
  } catch (e) {
    if (turn === loadTurn) error.value = e.message;
  }
}
async function loadQuestions(page = 1) {
  const turn = ++questionTurn,
    id = selected.value;
  const q = await api.get("/admin/qa/questions", {
    params: {
      roundId: id || undefined,
      page,
      scope: scope.value,
      q: query.value,
    },
  });
  if (turn !== questionTurn || id !== selected.value) return;
  questions.value = page === 1 ? q.items : questions.value.concat(q.items);
  questionPage.value = page;
  hasMore.value = q.hasMore;
  feedbackTotals.value = q.feedbackTotals || {};
}
async function loadDetail() {
  const turn = ++detailTurn,
    id = selected.value;
  error.value = "";
  checked.value = [];
  questions.value = [];
  round.value = null;
  try {
    const [r] = await Promise.all([
      id ? api.get("/admin/qa/rounds/" + id) : Promise.resolve(null),
      loadQuestions(1),
    ]);
    if (turn === detailTurn && id === selected.value) round.value = r;
  } catch (e) {
    if (turn === detailTurn) error.value = e.message;
  }
}
function editRound(r) {
  drawerError.value = "";
  editing.value = r
    ? {
        ...r,
        enabled: !!r.enabled,
        isCurrent: !!rounds.value.find((x) => x.id === r.id)?.isCurrent,
        closed: !!r.closed,
        cancelled: !!r.cancelled,
        archived: !!r.archived,
      }
    : {
        year: props.viewYear || new Date().getFullYear(),
        issue: Math.max(0, ...rounds.value.map((r) => r.issue)) + 1,
        title: "",
        description: "",
        capacity: 10,
        enabled: false,
        isCurrent: false,
        opensAt: "",
        closesAt: "",
        liveStartsAt: "",
        liveEndsAt: "",
        meetingUrl: "",
        meetingNumber: "",
        closed: false,
        archived: false,
        cancelled: false,
        cancelReason: "",
      };
  for (const [k] of times)
    editing.value[k] = editing.value[k]?.slice(0, 16) || "";
}
async function operation(fn) {
  if (busy.value) return;
  busy.value = true;
  drawerError.value = "";
  try {
    await fn();
  } catch (e) {
    drawerError.value = e.message;
    error.value = e.message;
  } finally {
    busy.value = false;
  }
}
async function saveRound() {
  await operation(async () => {
    const r = await api.post("/admin/qa/rounds", editing.value);
    selected.value = r.id;
    editing.value = null;
    await load();
  });
}
async function organize(q, status) {
  await operation(async () => {
    await api.post("/admin/qa/questions/" + q.id, {
      status,
      sortOrder: q.sortOrder,
    });
    await loadDetail();
  });
}
async function newMaterial(kind, m) {
  await operation(async () => {
    const roundId = selected.value;
    const full = m?.id ? await api.get("/admin/qa/materials/" + m.id) : m;
    if (roundId !== selected.value) return;
    draft.value = { kind, ...(full?.payload || {}), roundId };
    if (kind === "replay")
      video.value = {
        sourceType: "EXTERNAL",
        url: "",
        mediaAssetId: null,
        ...(full?.payload || {}),
      };
  });
}
async function editAnswer(q, a) {
  await newMaterial("answer", a);
  if (draft.value) draft.value.questionId = q.id;
}
async function saveMaterial() {
  await operation(async () => {
    await api.post("/admin/qa/materials", {
      ...draft.value,
      ...(draft.value.kind === "replay" ? video.value : {}),
      roundId: draft.value.roundId || null,
    });
    draft.value = null;
    await loadDetail();
  });
}
async function importFile(e) {
  const f = e.target.files[0];
  e.target.value = "";
  if (!f) return;
  if (f.size > 10 * 1024 * 1024) {
    drawerError.value = "文件不能超过 10MiB";
    return;
  }
  await operation(async () => {
    const target = draft.value;
    const form = new FormData();
    form.append("file", f);
    const r = await api.post("/admin/qa/transcript/import", form);
    if (draft.value === target && target) target.text = r.text;
  });
}
async function previewMaterial(m) {
  await operation(async () => {
    const roundId = selected.value;
    const material = await api.get("/admin/qa/materials/" + m.id);
    if (roundId !== selected.value) return;
    reviewing.value = material;
    privacyChecked.value = false;
  });
}
function review(m) {
  return previewMaterial(m);
}
async function finishReview() {
  await operation(async () => {
    await api.post("/admin/qa/materials/" + reviewing.value.id + "/review", {
      privacyChecked: privacyChecked.value,
    });
    reviewing.value = null;
    await loadDetail();
  });
}
async function publish(ids) {
  await operation(async () => {
    await api.post("/admin/qa/materials/publish", { ids: [...ids] });
    checked.value = [];
    await loadDetail();
  });
}
async function unpublish(m) {
  if (!confirm("撤下后会员将不能继续读取这份内容，确认撤下？")) return;
  await operation(async () => {
    await api.post("/admin/qa/materials/" + m.id + "/unpublish");
    await loadDetail();
  });
}
async function download(archive) {
  await operation(async () => {
    const r = await api.get("/admin/qa/rounds/" + selected.value + "/export", {
        params: { archive },
      }),
      url = URL.createObjectURL(
        new Blob([r.content], { type: "text/markdown;charset=utf-8" }),
      ),
      a = document.createElement("a");
    a.href = url;
    a.download = r.filename;
    a.click();
    URL.revokeObjectURL(url);
  });
}
watch([scope, query], () => {
  clearTimeout(searchTimer);
  questionTurn++;
  searchTimer = setTimeout(
    () => loadQuestions(1).catch((e) => (error.value = e.message)),
    250,
  );
});
watch(
  () => route.query.scope,
  (value) => {
    scope.value = value === "待回答" ? "待整理" : "全部";
  },
);
onBeforeUnmount(() => {
  clearTimeout(searchTimer);
  loadTurn++;
  detailTurn++;
  questionTurn++;
});
watch(() => props.viewYear, load);
onMounted(load);
defineExpose({ refreshData: load });
</script>
<style scoped>
.review-content {
  max-height: 50vh;
  overflow: auto;
  border: 1px solid var(--line);
  padding: 12px;
  margin: 12px 0;
}
.qa-admin {
  min-width: 0;
}
.qa-admin h2,
.qa-admin h3 {
  margin: 4px 0 12px;
}
.qa-admin p {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.75;
}
.qa-admin p b {
  display: block;
  font-size: 13px;
  color: var(--muted);
}
.row {
  flex-wrap: wrap;
  gap: 12px;
}
.actions {
  margin-top: 14px;
}
.material {
  border-top: 1px solid var(--line);
  margin-top: 16px;
  padding-top: 14px;
}
.qa-admin input[type="checkbox"] {
  width: auto;
  margin-right: 7px;
}
.grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}
.options {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin: 16px 0;
}
.options label,
.check {
  display: flex;
  align-items: center;
  line-height: 1.7;
}
.qa-drawer {
  width: min(720px, 100vw);
  max-width: 100%;
  box-sizing: border-box;
}
.editor {
  min-height: 280px;
}
.error {
  color: var(--gcw-legacy-a12d2d, #a12d2d);
  overflow-wrap: anywhere;
}
.publish {
  position: sticky;
  bottom: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  box-shadow: 0 4px 20px #0001;
}
.order {
  display: flex;
  gap: 8px;
  align-items: center;
  margin: 0;
  font-size: 13px;
}
.order input {
  width: 72px;
}
.tabs {
  overflow-x: auto;
}
.tabs button {
  white-space: nowrap;
}
.qa-admin details {
  margin-top: 15px;
}
.qa-admin select {
  max-width: 100%;
}
@media (max-width: 600px) {
  .grid {
    grid-template-columns: 1fr;
  }
  .qa-drawer {
    padding: 20px 16px;
  }
  .actions {
    gap: 8px;
  }
  .actions button {
    min-height: 42px;
  }
  .publish {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
