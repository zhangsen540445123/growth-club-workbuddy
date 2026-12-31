# API 契约

统一前缀：`/api`；成功响应 `{"code":200,"message":"success","data":...}`。
失败响应带 HTTP 状态、`code`、`message`、`errorCode`；登录态使用 `Authorization: Bearer <JWT>`。

## 认证

- `POST /auth/wechat/login` `{code, nickName?, avatarUrl?}` → 有效会员返回 token；其他微信身份返回 `requiresPhone` + `pendingToken`。小程序只提交 code，不强制头像昵称或手机号授权；响应增加 `phoneVerified`、`memberVerified`。
- `POST /auth/wechat/phone` `{pendingToken, phoneCode}` → 微信手机号 + pendingToken 换取会员 token；按手机号匹配名册并写入会员头像。
- `POST /auth/wechat/status` `{pendingToken}` → 只读返回微信身份验证标记及原因，不返回会员业务数据，不签发会员 token。
- `POST /admin/auth/login` `{username,password}` → 管理员 token。
- `GET /auth/me` → 当前身份摘要。
- 无手机号申请、撤回及后台审批接口见[无手机号会员申请](membership-applications.md)；有效会员权限不以是否绑定手机号为前提。

## 会员端（`/member/**`，需 MEMBER JWT）

- `GET /member/state`：V2.2 完整状态投影（profile/meta/config/posts/done/likes/saved/questions/reviews/drafts/activity/game/notifications/rules/archive/enums）。
- `GET /member/enums`：标签、分类、状态、权限矩阵与业务年度枚举。
- 课程：`POST /member/courses/{id}/view`、`POST /member/courses/mark`、`POST /member/courses/{id}/progress`。
- 动态：`GET /member/posts`、`POST /member/posts`、`DELETE /member/posts/{id}`、`POST /member/posts/{id}/like|bookmark`、`POST /member/comments`、`DELETE /member/comments/{id}`。
- 周复盘：`POST /member/reviews`（draft=true 保存草稿，否则提交并同步动态，同周幂等计分）。
- 答疑：`POST /member/questions`、`POST /member/questions/{id}/answers`。
- 档案：`POST /member/archive`（仅 `letter|vision|goals`）、`POST /member/profile`、`POST /member/profile/avatar`、`POST /member/profile/phone`（微信手机号授权后更新手机号）。
- 盲盒：`POST /member/boxes/open`。
- 通知：`GET /member/notifications`、`POST /member/notifications/{id}/read`、`POST /member/notifications/read-all`。

## 管理后台（`/admin/**`，需 ADMIN 账号）

- 状态与统计：`GET /admin/state`、`GET /admin/stats`、`GET /admin/course-stats`、`GET /admin/posts`。
- 课程与主题：`POST /admin/courses`、`POST /admin/courses/{id}/publish`、`POST /admin/month-themes`、`POST /admin/templates`、`POST /admin/review-questions`、`DELETE /admin/review-questions/{id}`。
- 课程支持 `sourceType=NONE`；课程、导入任务与视频资源的删除预检、版本确认和异步清理接口见[课程视频与联动删除](course-deletion.md)。
- 标签与配置：`POST/DELETE /admin/tags`、`POST /admin/config`。
- 会员与邀请：`POST /admin/invites`、`DELETE /admin/invites/{id}`、`POST /admin/members/import`、`POST /admin/members`、`POST /admin/members/role`。
- 内容审核：`POST /admin/posts/{id}`（精选/置顶/隐藏/编辑）、`POST /admin/posts/{id}/feedback`、`POST /admin/team-posts`。
- 答疑：`POST /admin/questions/{id}/answers`、`POST /admin/questions/{id}/status`。
- 公告与反馈：`POST /admin/announcements`、`POST /admin/announcements/{id}/publish`、`POST /admin/feedback`、`POST /admin/feedback/{id}/publish`。
- 规则与权限：`POST /admin/rules`、`POST /admin/badges`、`POST /admin/permissions`。
- 数据：`GET /admin/export`、`POST /admin/restore/preview`、`POST /admin/restore`、`POST /admin/export-csv`、`GET /admin/logs`、`POST /admin/logs/query`。
- 年度：`POST /admin/years`、`POST /admin/years/{year}/activate`。

## 文件

- `POST /api/files/upload`：multipart `file`，走登录鉴权；返回 `path/key/url`。
- `GET /api/files/public/{key}`：会员文件需要有效身份，随机 key 不代表匿名授权；主题/徽章素材可匿名读取，不允许目录穿越。

## 公开图文内容

匿名 `/public/contents` 列表、详情、关联图片，以及 `/admin/public-contents` 草稿、发布、下架、预览和独立图片接口，详见[公开浏览与会员验证](public-browsing.md)。公开数据不读取现有会员业务表，管理接口需要 `manage_public_content`。
