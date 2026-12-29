# 数据库设计

MySQL 8.4，Flyway 管理；每个表均使用 InnoDB、utf8mb4、`utf8mb4_unicode_ci`。

## 核心域

| 域 | 表 |
|---|---|
| 后台账号 | `sys_admin_users` |
| 年度 / 小组 / 会员 | `gcw_years`、`gcw_member_groups`、`gcw_profiles`、`gcw_member_invites`、`gcw_wechat_identities` |
| 课程与学习 | `gcw_month_themes`、`gcw_courses`、`gcw_assignment_templates`、`gcw_learning_progress`、`gcw_course_views`、`gcw_course_view_events` |
| 成长广场 | `gcw_tags`、`gcw_posts`、`gcw_post_likes`、`gcw_post_comments`、`gcw_post_bookmarks` |
| 周复盘 | `gcw_review_questions`、`gcw_weekly_reviews` |
| 答疑 | `gcw_questions`、`gcw_answers` |
| 独立公开内容 | `gcw_public_contents`、`gcw_public_images`、`gcw_public_content_images` |
| 通知与公告 | `gcw_notifications`、`gcw_announcements` |
| 成长反馈与游戏化 | `gcw_growth_feedback`、`gcw_growth_rules`、`gcw_badges`、`gcw_points_ledger`、`gcw_user_badges`、`gcw_badge_boxes`、`gcw_activity_log` |
| 权限、配置、文件与审计 | `gcw_role_permissions`、`gcw_app_config`、`gcw_files`、`gcw_audit_logs` |

## 迁移与种子

- `V1__init_schema.sql`：建表、唯一键与约束。
- `V2__seed_data.sql`：2026/2027 年度、3 个小组、2027 年 1 月主题、7 门课程与模板、4 个复盘问题、10 条生长值规则、9 枚徽章、9 个标签、应用配置、1 条默认公告、23×4 权限矩阵。`V3__wechat_profile.sql` 为 `gcw_wechat_identities` 增加微信昵称和头像字段，用于登录授权后、手机号认领前的资料暂存。
- 种子数据不包含官方动态、模拟会员或真实会员数据。
- `V14__public_contents.sql` 新增独立公开内容、图片与草稿/发布关联表及 `manage_public_content` 权限。不复制会员数据，备份版本为 2.8，详见[公开浏览与会员验证](public-browsing.md)。
- `V15__default_public_contents.sql` 仅对完全空的公开内容库初始化 3 篇课程、3 条答疑，均有完整原创正文并直接发布；存在任何运营记录时跳过，不覆盖编辑、不恢复已下架内容，不修改会员表。

## 幂等与约束

- `gcw_points_ledger` 唯一键 `(user_id, kind, ref_id)` 保证重复提交不重复加分。
- `gcw_post_likes` 主键 `(post_id, user_id)`、`gcw_post_bookmarks` 主键 `(post_id, user_id)` 保证点赞/收藏幂等。
- `gcw_weekly_reviews` 主键 `(user_id, week_start)` 保证同一周唯一。
- `gcw_member_invites.pending_phone_key` 生成列保证待认领手机号唯一。
- `gcw_notifications.announcement_notify_key` 防止同一会员重复收到同一条公告通知。
- 同一课程作业唯一性由会员提交 API 事务内校验，避免生成列外键组合限制导致 MySQL 8.4 约束失败。
