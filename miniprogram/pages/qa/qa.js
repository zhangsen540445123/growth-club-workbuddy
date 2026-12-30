const memberUi = require("../../behaviors/member-ui");
const { request, getToken } = require("../../services/request");
const model = require("../../utils/qa");
const share = require("../../utils/native-share");
Page({
  // prettier-ignore
  behaviors:[require('../../behaviors/appearance'), memberUi],
  data: {
    pageKey: "qa",
    tabs: ["本周答疑", "我的答疑", "往期答疑"],
    tab: "本周答疑",
    round: null,
    myQuestionSummary: "",
    items: [],
    rounds: [],
    query: "",
    page: 1,
    hasMore: false,
    qaLoading: false,
    qaError: "",
    years: [new Date().getFullYear()],
    archiveYear: new Date().getFullYear(),
    yearIndex: 0,
  },
  onShow: function () {
    share.enable(false);
    this.pageActive = true;
    const tb = this.getTabBar && this.getTabBar();
    if (tb) tb.setData({ selected: "qa" });
    this.loadMember();
  },
  onShareAppMessage: function () {
    return share.list("qa");
  },
  applyState: function () {
    const target = getApp().globalData.questionTarget;
    if (target) {
      delete getApp().globalData.questionTarget;
      wx.navigateTo({
        url: "/pages/qa-detail/qa-detail?kind=question&id=" + target,
      });
    }
    return this.loadQa();
  },
  onHide: function () {
    this.pageActive = false;
    clearTimeout(this.searchTimer);
    this.generation = (this.generation || 0) + 1;
  },
  onUnload: function () {
    this.pageActive = false;
    clearTimeout(this.searchTimer);
    this.generation = (this.generation || 0) + 1;
  },
  onPullDownRefresh: function () {
    if(!this.data.bound)return this.pullDownRefresh();
    require("../../services/appearance").refresh(true);
    return this.refresh().finally(() => wx.stopPullDownRefresh());
  },
  loadQa: async function () {
    const previousToken = this.qaToken;
    this.qaToken = getToken();
    const turn = (this.generation = (this.generation || 0) + 1);
    this.setData({
      qaLoading: true,
      qaError: "",
      items: [],
      rounds: [],
      page: 1,
      hasMore: false,
      myQuestionSummary: "",
      ...(previousToken !== this.qaToken ? { round: null } : {}),
    });
    try {
      const current = await request("/member/qa/current");
      if (
        turn !== this.generation ||
        this.qaToken !== getToken() ||
        !this.pageActive
      )
        return;
      this.setData({
        round: model.round(current.round),
        myQuestionSummary: "",
      });
      this.loadOwnSummary(current.round, turn);
      await this.loadPage(1, turn);
    } catch (e) {
      if (
        turn === this.generation &&
        this.qaToken === getToken() &&
        this.pageActive
      )
        this.setData({ qaError: e.message });
    } finally {
      if (
        turn === this.generation &&
        this.qaToken === getToken() &&
        this.pageActive
      )
        this.setData({ qaLoading: false });
    }
  },
  loadOwnSummary: async function (round, turn) {
    if (!round || !round.submitted || !round.myQuestionId) return;
    try {
      const q = await request("/member/qa/questions/" + round.myQuestionId, {
        timeout: 5000,
      });
      if (
        turn === this.generation &&
        this.qaToken === getToken() &&
        this.pageActive
      )
        this.setData({
          myQuestionSummary: String(q.problem || q.summary || "").slice(0, 160),
        });
    } catch (_) {
      // The confirmed submission and its navigation remain usable if this optional summary fails.
    }
  },
  openQaPrimary: function () {
    const r = this.data.round;
    if (!r) return;
    if (r.hero.action === "submit" && r.canSubmit) return this.openQuestion();
    if (r.hero.action === "mine" && r.submitted && r.myQuestionId)
      return this.openItem({
        currentTarget: { dataset: { id: r.myQuestionId } },
      });
    if (r.hero.action === "meeting")
      return wx.setClipboardData({
        data: [r.title, r.liveText, r.meetingNumber, r.meetingUrl]
          .filter(Boolean)
          .join("\n"),
      });
    return this.openRound({ currentTarget: { dataset: { id: r.id } } });
  },
  loadPage: async function (page, turn) {
    turn = turn || this.generation;
    if (this.pageBusy === turn) return;
    this.pageBusy = turn;
    try {
      if (this.data.tab === "往期答疑") {
        const r = await request("/member/qa/rounds", {
          data: { year: this.data.archiveYear, page: page },
        });
        if (
          turn !== this.generation ||
          this.qaToken !== getToken() ||
          !this.pageActive
        )
          return;
        const years = r.years.length ? r.years : [this.data.archiveYear];
        this.setData({
          rounds:
            page === 1
              ? r.items.map(model.round)
              : this.data.rounds.concat(r.items.map(model.round)),
          page: page,
          hasMore: r.hasMore,
          years: years,
          yearIndex: Math.max(0, years.indexOf(this.data.archiveYear)),
        });
      } else {
        if (
          this.data.tab === "本周答疑" &&
          !this.data.round &&
          !this.legacyMode
        )
          return;
        const data = { page: page, q: this.data.query };
        if (this.data.tab === "我的答疑") data.mine = true;
        else if (this.legacyMode) data.year = this.data.archiveYear;
        else data.roundId = this.data.round.id;
        const r = await request("/member/qa/questions", { data: data });
        if (
          turn !== this.generation ||
          this.qaToken !== getToken() ||
          !this.pageActive
        )
          return;
        this.setData({
          items: page === 1 ? r.items : this.data.items.concat(r.items),
          page: page,
          hasMore: r.hasMore,
        });
      }
    } finally {
      if (this.pageBusy === turn) this.pageBusy = false;
    }
  },
  onReachBottom: function () {
    if (!this.data.hasMore || this.pageBusy === this.generation) return;
    this.loadPage(this.data.page + 1).catch((e) =>
      this.setData({ qaError: e.message }),
    );
  },
  changeTab: function (e) {
    this.legacyMode = false;
    this.setData({
      legacyMode: false,
      tab: e.currentTarget.dataset.tab,
      query: "",
    });
    this.loadQa();
  },
  changeYear: function (e) {
    const i = Number(e.detail.value);
    this.setData({ yearIndex: i, archiveYear: this.data.years[i] });
    this.loadQa();
  },
  searchQuestions: function (e) {
    this.setData({ query: e.detail.value });
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.loadQa(), 300);
  },
  openItem: function (e) {
    wx.navigateTo({
      url:
        "/pages/qa-detail/qa-detail?kind=question&id=" +
        e.currentTarget.dataset.id,
    });
  },
  openRound: function (e) {
    wx.navigateTo({
      url:
        "/pages/qa-detail/qa-detail?kind=round&id=" +
        e.currentTarget.dataset.id,
    });
  },
  legacy: function () {
    this.legacyMode = true;
    this.setData({ tab: "本周答疑", legacyMode: true });
    this.loadQa();
  },
});
