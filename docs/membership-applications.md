# 无手机号会员申请

## 使用流程

微信登录后，在「我的 → 验证会员身份」选择「没有可用手机号？申请人工审核」。姓名（1–30 字）和申请理由（1–1000 字）必填，微信号或邮箱（最多 200 字）选填。申请资料仅申请人和具有会员管理权限的团队可见，不出现在广场或公开内容中。

同一微信身份只允许一条待审核申请。待审核时可撤回；驳回或撤回后可修改资料重新提交，历史记录保留。客户端草稿按接口环境及微信身份隔离，网络失败保留输入。待审核或驳回不授予会员权限。

后台在「会员与权益 → 入会申请」处理申请：

1. 按状态筛选或姓名查询，打开审核抽屉核对资料。
2. 审核通过时可创建普通会员，或关联已有的待认领普通会员名册。关联名册另需 `manage_invites` 权限，继承原会员编号、加入年份、小组和权益。
3. 不通过必须填写原因。申请人返回验证页或刷新审核结果后可查看原因并重提。
4. 通过后申请人刷新审核结果，客户端重新执行微信登录取得正常会员令牌，不要求手机号授权。

人工审核会员的权限与普通会员相同，手机号为 SQL `NULL`，不会伪造手机号，也不会把名册登记电话当作已验证手机号。没有手机号时不请求九宫格年度目标；手动填写目标保持可用。后续通过微信授权绑定手机号，保留会员编号与历史内容。停用会员不能通过重新申请绕过限制。

## 接口

以下路径相对于 `/api`。成功及错误包装沿用现有接口约定。

| 方法和路径 | 请求与用途 |
|---|---|
| `POST /auth/wechat/membership-applications/current` | `pendingToken`；返回最新申请、最近 20 条历史、`canApply` 和限制原因 |
| `POST /auth/wechat/membership-applications` | `pendingToken, displayName, reason, contactHint?, requestKey`；同请求键和内容重复提交幂等 |
| `POST /auth/wechat/membership-applications/{id}/withdraw` | `pendingToken, version`；仅本人撤回待审核申请 |
| `GET /admin/membership-applications` | `status, search, page, size`；默认待审核、每页 20 条 |
| `GET /admin/membership-applications/candidates` | `search`；可关联的待认领普通会员名册 |
| `GET /admin/membership-applications/{id}` | 申请详情及同一身份最近 20 条历史 |
| `POST /admin/membership-applications/{id}/review` | `version, decision`；驳回附 `rejectionReason`，通过附 `inviteId` 或新会员资料 |

`decision` 仅允许 `APPROVED/REJECTED`。新会员资料为 `displayName, joinedYear, groupNo, rights`。修改版本不一致返回 `409 application_conflict`，前端要求刷新后重审。后台接口均要求 `manage_members`，关联名册另要求 `manage_invites`。

## 数据、发布与回退

- Flyway V20 新增 `gcw_membership_applications` 及会员档案来源字段，不改历史脚本、不改现有手机号。
- 申请状态为 `PENDING/APPROVED/REJECTED/WITHDRAWN/CLOSED`。手机号认领成功时关闭原待审核申请，避免二次审批。
- 身份变更、审核和名册认领共用现有身份事务锁；待审核唯一键、请求键、版本和事务共同保证幂等及并发一致性。审核成功通知与会员写入在同一事务中。
- 备份版本升为 `2.11`，包含微信身份、手机号验证证明及申请记录。已有人工审批身份或申请时拒绝旧格式覆盖；人工会员缺少绑定的备份也拒绝恢复。
- 会员换号迁移同步申请的会员引用，审批历史仍保留。无手机号会员需先完成手机号绑定后，才使用原有按手机号迁移入口。
- 无新增环境变量。测试与生产使用相同代码，发布仍遵守项目七步流程。
- 回退应用前应评估已有人工审核会员。旧版小程序可能继续要求手机号；不可通过删除 V20 表或申请记录回退。保留数据，优先回退到兼容 V20 的版本或前向修复。
- 新控件继承两套皮肤现有变量，不改变皮肤包格式和固定预览页。

## 验收边界

自动验证涵盖提交校验、账号草稿隔离、重复提交、并发审批、撤回重提、名册关联、不冒认手机号、停用保护、后续绑定、备份和无手机号年度目标。后台检查两套皮肤及 390/768/1440px；小程序使用本地隔离数据检查表单及审核状态。真实微信登录和真实手机号授权需在体验版或真机补测，不将模拟令牌测试视为真实微信端到端验收。
