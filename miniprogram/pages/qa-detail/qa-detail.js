const memberUi = require("../../behaviors/member-ui");
const { request, getToken } = require("../../services/request");
const { currentBaseUrl } = require("../../config/env");
const model = require("../../utils/qa");
const store = require("../../utils/identityStore");
Page({
  // prettier-ignore
  behaviors:[require('../../behaviors/appearance'), memberUi],
  data: {
    pageKey: "qa-detail",
    kind: "round",
    id: 0,
    round: null,
    item: null,
    items: [],
    page: 1,
    hasMore: false,
    detailLoading: false,
    detailError: "",
    videoUrl: "",
    videoPosition: 0,
    videoRate: 1,
    videoAutoplay: true,
    visibleTranscript: [],
    transcriptPage: 0,
    transcriptMore: false,
    transcriptReady: false,
  },
  onLoad: function (o) {
    this.initAppearance();
    this.seekTo = Math.max(0, Number(o.seconds) || 0);
    this.setData({
      kind: o.kind === "question" ? "question" : "round",
      id: Number(o.id) || 0,
    });
  },
  onShow: function () {
    this.pageActive = true;
    this.loadMember();
  },
  applyState: function () {
    if (!this.data.videoUrl) return this.loadDetail();
  },
  onPullDownRefresh: function () {
    return this.loadDetail().finally(() => wx.stopPullDownRefresh());
  },
  onHide: function () {
    this.pageActive = false;
    this.turn = (this.turn || 0) + 1;
    this.stopVideo();
  },
  onUnload: function () {
    this.pageActive = false;
    this.turn = (this.turn || 0) + 1;
    this.stopVideo();
    this.disposeAppearance();
  },
  valid: function (turn, token) {
    return turn === this.turn && token === getToken() && this.pageActive;
  },
  back: function () {
    wx.navigateBack({
      fail: function () {
        wx.switchTab({ url: "/pages/qa/qa" });
      },
    });
  },
  loadDetail: async function () {
    const turn = (this.turn = (this.turn || 0) + 1),
      token = getToken();
    this.stopVideo();
    this.setData({
      detailLoading: true,
      detailError: "",
      item: null,
      round: null,
    });
    try {
      let r = null,
        q = null;
      if (this.data.kind === "question") {
        q = await request("/member/qa/questions/" + this.data.id);
        if (q.roundId) r = await request("/member/qa/rounds/" + q.roundId);
      } else r = await request("/member/qa/rounds/" + this.data.id);
      if (!this.valid(turn, token)) return;
      this.transcriptOffsets = [0];
      this.setData({
        item: q,
        round: model.round(r),
        replay: !!r && r.materials.some((m) => m.kind === "replay"),
        transcriptReady:
          !!r && r.materials.some((m) => m.kind === "transcript"),
        visibleTranscript: [],
        transcriptPage: 0,
        transcriptMore: false,
      });
      if (this.data.kind === "round") {
        await this.loadItems(1, turn);
        if (this.data.transcriptReady) await this.readTranscript(0, turn);
        if (this.seekTo > 0 && this.valid(turn, token) && this.data.replay)
          await this.play();
      }
    } catch (e) {
      if (this.valid(turn, token)) this.setData({ detailError: e.message });
    } finally {
      if (this.valid(turn, token)) this.setData({ detailLoading: false });
    }
  },
  loadItems: async function (page, turn) {
    turn = turn || this.turn;
    const token = getToken();
    const result = await request("/member/qa/questions", {
      data: { roundId: this.data.id, page: page },
    });
    if (this.valid(turn, token))
      this.setData({
        items: page === 1 ? result.items : this.data.items.concat(result.items),
        page: page,
        hasMore: result.hasMore,
      });
  },
  onReachBottom: function () {
    if (this.data.kind !== "round" || !this.data.hasMore || this.itemsBusy)
      return;
    this.itemsBusy = true;
    this.loadItems(this.data.page + 1)
      .catch((e) => this.setData({ detailError: e.message }))
      .finally(() => {
        this.itemsBusy = false;
      });
  },
  readTranscript: async function (page, turn) {
    turn = turn || this.turn;
    const token = getToken(),
      readTurn = (this.readTurn = (this.readTurn || 0) + 1);
    const result = await request(
      "/member/qa/rounds/" + this.data.round.id + "/transcript",
      { data: { offset: this.transcriptOffsets[page] || 0 } },
    );
    if (!this.valid(turn, token) || readTurn !== this.readTurn) return;
    this.transcriptOffsets[page + 1] = result.nextOffset;
    this.setData({
      visibleTranscript: [result.text],
      transcriptPage: page,
      transcriptMore: result.hasMore,
    });
  },
  moreTranscript: function () {
    this.readTranscript(this.data.transcriptPage + 1).catch((e) =>
      this.setData({ detailError: e.message }),
    );
  },
  previousTranscript: function () {
    if (this.data.transcriptPage > 0)
      this.readTranscript(this.data.transcriptPage - 1).catch((e) =>
        this.setData({ detailError: e.message }),
      );
  },
  openQuestion: function () {
    this.setData({
      uiQuestionId: 0,
      uiRoundId: this.data.round.id,
      uiPanel: "question",
    });
  },
  openItem: function (e) {
    wx.navigateTo({
      url:
        "/pages/qa-detail/qa-detail?kind=question&id=" +
        e.currentTarget.dataset.id,
    });
  },
  openRound: function () {
    if (this.data.round)
      wx.navigateTo({
        url: "/pages/qa-detail/qa-detail?kind=round&id=" + this.data.round.id,
      });
  },
  answerVideo: function (e) {
    if (this.data.round)
      wx.navigateTo({
        url:
          "/pages/qa-detail/qa-detail?kind=round&id=" +
          this.data.round.id +
          "&seconds=" +
          e.currentTarget.dataset.seconds,
      });
  },
  edit: function () {
    this.setData({
      uiQuestionId: this.data.item.id,
      uiRoundId: this.data.item.roundId,
      uiPanel: "question",
    });
  },
  withdraw: function () {
    const that = this,
      token = getToken(),
      q = this.data.item;
    const stillHere = () =>
      token === getToken() &&
      that.pageActive &&
      that.data.kind === "question" &&
      Number(that.data.id) === Number(q.id);
    wx.showModal({
      title: "撤回问题",
      content: "撤回会释放本期名额，重新提交时需再次检查剩余名额。",
      success: async function (r) {
        if (!r.confirm || !stillHere()) return;
        try {
          await request("/member/qa/questions/" + q.id + "/withdraw", {
            method: "POST",
            data: { version: q.version },
          });
          if (stillHere()) await that.loadDetail();
        } catch (e) {
          if (stillHere()) that.setData({ detailError: e.message });
        }
      },
    });
  },
  feedback: async function (e) {
    if (this.feedbackBusy) return;
    this.feedbackBusy = true;
    const turn = this.turn,
      token = getToken();
    try {
      const f = Object.assign(
        { inspired: false, tryIt: false },
        this.data.item.feedback,
      );
      f[e.currentTarget.dataset.key] = !f[e.currentTarget.dataset.key];
      const q = await request(
        "/member/qa/questions/" + this.data.item.id + "/feedback",
        { method: "POST", data: f },
      );
      if (this.valid(turn, token)) this.setData({ item: q });
    } catch (e) {
      if (this.valid(turn, token)) this.setData({ detailError: e.message });
    } finally {
      this.feedbackBusy = false;
    }
  },
  answer: function () {
    this.setData({ uiQuestionId: this.data.item.id, uiPanel: "answer" });
  },
  copyMeeting: function () {
    const r = this.data.round;
    wx.setClipboardData({
      data: [r.title, r.liveText, r.meetingNumber, r.meetingUrl]
        .filter(Boolean)
        .join(String.fromCharCode(10)),
    });
  },
  play: async function (recover) {
    if (this.videoOpening || !this.data.round || !this.pageActive) return;
    this.videoOpening = true;
    const turn = (this.videoTurn = (this.videoTurn || 0) + 1),
      token = getToken();
    try {
      const result = await request(
        "/member/qa/rounds/" + this.data.round.id + "/playback",
        { method: "POST" },
      );
      if (turn !== this.videoTurn || token !== getToken() || !this.pageActive)
        return;
      let url = result.url;
      if (url.indexOf("/api/") === 0)
        url = currentBaseUrl().split("/api")[0] + url;
      const restoring = recover === true,
        pos = restoring
          ? this.position || 0
          : this.seekTo ||
            Number(
              (store.readDrafts()["qa-video:" + this.data.round.id] || {})
                .position,
            ) ||
            0;
      if (!restoring) this.videoRecovered = false;
      this.setData({
        videoUrl: url,
        videoShow: true,
        videoPosition: pos,
        videoAutoplay: !restoring || !!this.playing,
      });
      this.seekTo = 0;
      clearTimeout(this.videoTimer);
      const expires = Date.parse(result.expiresAt);
      if (isFinite(expires))
        this.videoTimer = setTimeout(
          () => this.play(true),
          Math.max(1000, expires - Date.now() - 60000),
        );
    } catch (e) {
      if (turn === this.videoTurn && token === getToken() && this.pageActive)
        this.setData({ detailError: e.message });
    } finally {
      this.videoOpening = false;
    }
  },
  videoReady: function () {
    wx.createVideoContext("qa-video", this).playbackRate(this.data.videoRate);
  },
  videoPlay: function () {
    this.playing = true;
  },
  videoPause: function () {
    this.playing = false;
  },
  videoError: function () {
    if (!this.videoRecovered) {
      this.videoRecovered = true;
      this.play(true);
    } else this.setData({ detailError: "视频暂时无法播放，请重试。" });
  },
  videoTime: function (e) {
    this.position = e.detail.currentTime;
    if (!this.lastSave || Date.now() - this.lastSave > 5000) {
      this.lastSave = Date.now();
      store.writeDraft("qa-video:" + this.data.round.id, {
        position: this.position,
      });
    }
  },
  stopVideo: function () {
    clearTimeout(this.videoTimer);
    this.videoTurn = (this.videoTurn || 0) + 1;
    this.videoOpening = false;
    if (this.data.videoUrl) {
      wx.createVideoContext("qa-video", this).pause();
      this.setData({ videoUrl: "", videoShow: false });
    }
  },
  speed: function () {
    const that = this;
    wx.showActionSheet({
      itemList: ["0.75 倍", "正常", "1.25 倍", "1.5 倍", "2 倍"],
      success: function (e) {
        const rate = [0.75, 1, 1.25, 1.5, 2][e.tapIndex];
        wx.createVideoContext("qa-video", that).playbackRate(rate);
        that.setData({ videoRate: rate });
      },
    });
  },
});
