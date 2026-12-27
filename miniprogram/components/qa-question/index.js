const { request, getToken } = require("../../services/request");
const store = require("../../utils/identityStore");
const { submissionReward } = require("../../utils/celebration");
const fields = [
  {
    key: "situation",
    letter: "S",
    label: "背景 Situation",
    hint: "先说说你遇到了什么情境。",
  },
  {
    key: "problem",
    letter: "P",
    label: "问题 Problem",
    hint: "你真正想解决的困惑是什么？",
  },
  {
    key: "actionText",
    letter: "A",
    label: "尝试 Action",
    optional: true,
    hint: "已经做过哪些尝试，效果如何？",
  },
  {
    key: "helpText",
    letter: "H",
    label: "期待 Help",
    hint: "希望从这次答疑中获得什么帮助？",
  },
];
Component({
  // prettier-ignore
  behaviors:[require('../../behaviors/appearance')],
  properties: {
    show: Boolean,
    questionId: { type: Number, value: 0 },
    roundId: { type: Number, value: 0 },
  },
  data: {
    loading: false,
    saving: false,
    error: "",
    round: null,
    conflict: false,
    form: {},
    fields: fields,
    visLabels: ["仅自己可见（隐私）", "大家都可以见（公开）"],
  },
  observers: {
    show: function (show) {
      if (show) this.load();
      else this.generation = (this.generation || 0) + 1;
    },
  },
  lifetimes: {
    detached: function () {
      this.generation = (this.generation || 0) + 1;
    },
  },
  methods: {
    noop: function () {},
    close: function () {
      if (!this.data.saving) this.triggerEvent("close");
    },
    active: function (turn, token) {
      return turn === this.generation && token === getToken() && this.data.show;
    },
    load: async function () {
      const turn = (this.generation = (this.generation || 0) + 1),
        token = getToken();
      this.draftKey = null;
      this.setData({
        loading: true,
        saving: false,
        error: "",
        round: null,
        conflict: false,
      });
      try {
        let q = null,
          r;
        if (this.data.questionId) {
          q = await request("/member/qa/questions/" + this.data.questionId);
          if (!q.roundId) throw new Error("历史提问不支持修改。");
          r = await request("/member/qa/rounds/" + q.roundId);
        } else
          r = this.data.roundId
            ? await request("/member/qa/rounds/" + this.data.roundId)
            : (await request("/member/qa/current")).round;
        if (!this.active(turn, token)) return;
        if (!r) throw new Error("目前没有开放的答疑期。");
        if (!q && r.myQuestionId)
          q = await request("/member/qa/questions/" + r.myQuestionId);
        if (!this.active(turn, token)) return;
        if (!(q && !q.withdrawn ? r.canEdit : r.canSubmit))
          throw new Error(
            r.submitted
              ? "本期已截止，问题仍可在“我的答疑”查看。"
              : r.phase === "full"
                ? "本期名额已满。"
                : "当前不在开放提问时间内。",
          );
        this.draftKey = "qa:" + r.id;
        this.ownerToken = token;
        this.editing = !!(q && !q.withdrawn);
        const base = {
          situation: (q && q.situation) || "",
          problem: (q && q.problem) || "",
          actionText: (q && q.actionText) || "",
          helpText: (q && q.helpText) || "",
          visibility: (q && q.visibility) || "private",
          version: q ? q.version : r.myVersion || 0,
        };
        const draft = store.readDrafts()[this.draftKey];
        this.serverForm = base;
        const conflict =
          !!draft && Number(draft.version) !== Number(base.version);
        this.setData({
          round: r,
          form: draft || base,
          serverPreview: [
            base.situation,
            base.problem,
            base.actionText,
            base.helpText,
          ].join(" · "),
          conflict: conflict,
          error: conflict
            ? "此草稿对应的旧版本已在其他设备修改。草稿已保留，请先核对服务器版本。"
            : "",
        });
      } catch (e) {
        if (this.active(turn, token)) this.setData({ error: e.message });
      } finally {
        if (this.active(turn, token)) this.setData({ loading: false });
      }
    },
    useServer: function () {
      this.setData({
        form: Object.assign({}, this.serverForm),
        conflict: false,
        error: "",
      });
      this.persist();
    },
    keepDraft: function () {
      this.setData({
        "form.version": this.serverForm.version,
        conflict: false,
        error: "已保留草稿，请核对后再提交。",
      });
      this.persist();
    },
    input: function (e) {
      const key = e.currentTarget.dataset.key;
      if (!fields.some((f) => f.key === key)) return;
      this.setData({ ["form." + key]: e.detail.value });
      this.persist();
    },
    visibility: function (e) {
      this.setData({
        "form.visibility": Number(e.detail.value) ? "public" : "private",
      });
      this.persist();
    },
    persist: function () {
      if (this.draftKey && this.ownerToken === getToken())
        store.writeDraft(this.draftKey, this.data.form);
    },
    submit: async function () {
      if (this.data.saving || !this.data.round || this.data.conflict) return;
      const f = this.data.form,
        turn = this.generation,
        token = getToken();
      if (token !== this.ownerToken) return this.load();
      if (!f.situation.trim() || !f.problem.trim() || !f.helpText.trim())
        return this.setData({ error: "请填写背景、问题和期待。" });
      if (fields.some((x) => String(f[x.key] || "").length > 2000))
        return this.setData({ error: "每个字段最多 2000 字。" });
      this.setData({ saving: true, error: "" });
      this.persist();
      try {
        const result = await request("/member/qa/questions", {
          method: "POST",
          data: Object.assign({ roundId: this.data.round.id }, f),
        });
        if (!this.active(turn, token)) return;
        store.clearDraft(this.draftKey);
        this.triggerEvent(
          "done",
          submissionReward(result, "question", this.editing),
        );
      } catch (e) {
        if (this.active(turn, token)) {
          if (e.status === 409 || e.code === "qa_changed") await this.load();
          else this.setData({ error: e.message, conflict: false });
        }
      } finally {
        if (this.active(turn, token)) this.setData({ saving: false });
      }
    },
  },
});
