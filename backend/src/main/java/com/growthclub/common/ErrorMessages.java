package com.growthclub.common;

import java.util.Map;

public final class ErrorMessages {
  private ErrorMessages() {}
  public static final Map<String, String> MESSAGES = Map.ofEntries(
    Map.entry("login_required", "请先登录后再操作。"),
    Map.entry("membership_required", "找不到用户信息，请联系运营确认手机号是否已导入名册。"),
    Map.entry("forbidden", "当前身份没有这项操作的权限，请联系管理员。"),
    Map.entry("invalid_input", "填写内容有误，请检查后重试。"),
    Map.entry("method_not_allowed", "请求方式不正确，请刷新后重试。"),
    Map.entry("unsupported_media_type", "请求内容格式不支持，请检查后重试。"),
    Map.entry("invalid_tag", "该标签未在后台启用，请在「标签管理」中确认。"),
    Map.entry("invalid_image_path", "图片路径不属于当前账号，请重新选择图片。"),
    Map.entry("empty_body", "先写下一句话吧。"),
    Map.entry("title_required", "请填写标题。"),
    Map.entry("title_and_body_required", "标题和正文都要填写。"),
    Map.entry("not_found", "没有找到这条记录，可能已被删除。"),
    Map.entry("course_not_found", "课程不存在或尚未发布。"),
    Map.entry("post_not_visible", "这条内容当前不可见。"),
    Map.entry("assignment_already_submitted", "这门课的作业已经提交过了，可以直接编辑原作业。"),
    Map.entry("official_post_readonly", "官方团队动态不能在会员前台删除。"),
    Map.entry("cannot_deactivate_self", "不能停用自己的账号。"),
    Map.entry("protected_tag", "「全部」是系统保留分类，不能删除。"),
    Map.entry("unknown_kind", "未知的生长值事件类型。"),
    Map.entry("event_not_found", "未找到对应的真实事件，本次不计生长值。"),
    Map.entry("source_must_be_human", "本阶段成长反馈只能由人工编辑，不能标记为 AI 生成。"),
    Map.entry("too_many_members", "一次最多导入 200 位会员，请分批导入。"),
    Map.entry("invalid_status", "答疑状态不在允许范围内。"),
    Map.entry("no_view", "请先打开课程视频，再记录播放进度。"),
    Map.entry("question_not_found", "没有找到这条答疑。"),
    Map.entry("contact_mismatch", "登录手机号与登记的不一致，请联系运营。"),
    Map.entry("invalid_contact_phone", "请填写正确的 11 位手机号。"),
    Map.entry("phone_required", "请用手机号完成身份认领。"),
    Map.entry("not_registered", "找不到用户信息，请联系运营确认手机号是否已导入名册。"),
    Map.entry("invite_expired", "会员名册已过期，请联系运营。"),
    Map.entry("rate_limited", "操作太频繁，请稍后再试。")
  );
  public static String of(String code) { return MESSAGES.getOrDefault(code, code); }
}
