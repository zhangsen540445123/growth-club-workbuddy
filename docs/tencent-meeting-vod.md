# 腾讯会议录像与阿里云 VOD

## 范围与入口

课程管理新增「腾讯会议录像」「导入任务」「VOD 视频资源」页签。只有具有 `manage_courses` 权限的账号能查询、导入、预览、下载内部 TXT 或删除视频。

流程：选择日期范围和录制文件 → 下载到服务器媒体目录 → 检查 MP4/H.264/AAC → OSS 分片上传 → 等待指定 VOD 模板转码 → 验证 MP4、HLS 地址可读取 → 视频就绪 → 关联课程 → 按原课程发布流程发布。

本期仅腾讯会议导入使用 VOD。已有外链、磁盘上传和答疑视频继续使用原有实现。TXT 仅作为团队内部资料，不自动发布到会员端，不参与字幕显示。不会自动调用 AI、修改腾讯会议共享设置或删除腾讯会议源录像。

## 环境配置

配置项在 `.env.example` 底部的人工维护区域，`docker-compose.yml` 已透传；不要把实际密钥提交到仓库。

| 变量 | 说明 |
| --- | --- |
| `MEETING_APP_ID` | 腾讯会议企业 ID，即请求头 AppId |
| `MEETING_SDK_ID` | 腾讯会议应用 ID，即请求头 SdkId |
| `MEETING_SECRET_ID` / `MEETING_SECRET_KEY` | 腾讯会议企业自建应用凭据 |
| `MEETING_OPERATOR_ID` | 有权访问录像的企业 UserID |
| `VOD_ENABLED` | 开启本环境的 VOD 功能，默认 false |
| `VOD_ENVIRONMENT` | 必须明确填写 `test` 或 `prod`，不由域名推断 |
| `VOD_REGION` | 当前使用 `cn-shanghai` |
| `VOD_APP_ID` | 当前使用同一个 `app-1000000` |
| `VOD_ACCESS_KEY_ID` / `VOD_ACCESS_KEY_SECRET` | 允许使用同一个 RAM 用户凭据 |
| `VOD_CATEGORY_ID` | 本环境专用分类 ID，分类名称必须是 `growth-test` 或 `growth-prod` |
| `VOD_TEMPLATE_GROUP_ID` | 同应用的转码模板组，包含非加密 MP4 和 HLS，编码 H.264/AAC |
| `VOD_OUTPUT_TYPE` | 未配加速域名使用 `oss`；配好 CDN、HTTPS、鉴权后再改为 `cdn` |
| `VOD_AUTH_SECONDS` | 播放签名时长，默认 600 秒，允许 60–3600 秒 |
| `VOD_STAGING_MAX_BYTES` | 本环境中转保留额度，默认 20GiB，包括成功后保留的原文件 |
| `VOD_RETENTION_DAYS` | 成功后中转原文件保留天数，默认 7 |
| `VOD_WORKER_ENABLED` | 后台传输开关，默认 false；配置核对后再开启 |
| `VOD_CALLBACK_URL` / `VOD_CALLBACK_KEY` | 可选；未部署回调时两项留空，使用有界轮询即可 |

仍需要现有 `MEDIA_ENABLED`、`MEDIA_ROOT`、`MEDIA_VOLUME_ID` 及磁盘预检配置。单个录像继续受 `MEDIA_MAX_BYTES` 限制，默认 2GiB。下载不绕过既有磁盘目录身份、权限、剩余空间保护。

RAM 最少需要：`vod:GetCategories`、`vod:GetTranscodeTemplateGroup`、`vod:CreateUploadVideo`、`vod:RefreshUploadVideo`、`vod:GetVideoInfo`、`vod:GetPlayInfo`、`vod:DeleteVideo`。OSS 分片操作使用 VOD 返回的临时上传凭据，不将长期 AK/SK 下发到浏览器或小程序。

首次配置后，在视频管理页点击「核对并启用环境」。系统检查分类、模板，并把环境和应用写入本数据库的唯一绑定记录。后续修改环境名称不能给既有数据改归属。生产必须创建独立的 `growth-prod` 分类，不能复用测试分类。

同账号同应用隔离属于业务数据隔离，不是独立 RAM 权限隔离。拥有该共享凭据或阿里云控制台权限的人仍可能直接操作两个环境的资源。应用内的查询、任务、播放和删除同时校验本地环境、应用、分类、云端 ReferenceId。

## 状态、续传与清理

- 任务状态：`QUEUED → DOWNLOADING → UPLOADING → TRANSCODING → READY`。失败可继续；暂停、取消和重试带任务版本，旧操作不会覆盖新状态。
- 腾讯下载地址在使用时重新获取；Range 续传同时检查 ETag/Last-Modified、文件大小。源文件改变时停止，要求重新导入。
- 中转文件通过 ffprobe 检查编码并计算 SHA-256；恢复上传前重新校验内容。
- OSS 使用 8MiB 分片，支持查询已有分片及刷新临时凭据；ReferenceId 用于找回已创建的云端视频，减少中断后的重复上传。
- 网络类失败按 5、30、120 秒重试；持续失败进入待处理状态。转码按 15、60、300 秒逐步降低查询频率，超过 24 小时转为待处理。
- TXT 最大 10MiB、50 万字符，使用 UTF-8。缺少 TXT 不阻止视频完成；TXT 获取失败可单独重试，不改变已就绪的视频状态。
- 同环境同录像文件只有一个未删除资源；删除后可以重新导入。关联中的视频禁止删除。取消仍在执行的任务后，需等后台释放租约才能删除。
- 成功原文件保留 7 天，之后自动清理；取消任务清理中转。失败任务不会按成功规则清理，可取消以释放保留额度。清理只操作任务自己的中转文件，不删除正式课程磁盘文件。
- 路径：`MEDIA_ROOT/staging/vod/{environment}/{importId}.mp4`；内部 TXT：`MEDIA_ROOT/internal/vod/{environment}/{assetId}.txt`。这两个目录不能加入 Nginx 的公开文件 location。

## 播放与主题

课程保存 `sourceType=VOD`、`vodAssetId` 和 `vodDownloadAllowed`。不持久化临时播放 URL。统一接口 `POST /api/member/courses/{id}/playback` 在每次取址时校验有效会员、课程发布状态、本环境资产和云端归属，返回 HTTPS 签名地址、到期时间和 MP4/HLS 选项。

小程序优先 HLS，播放器异常时最多回退一次 MP4；提前续取播放地址并恢复位置、播放状态、倍速。页面隐藏、关闭或销毁后清理计时器及旧请求结果。VOD 默认没有下载入口；课程明确开启后，后端才允许 `purpose=download` 并返回 MP4。

短效签名不能阻止录屏，也不能立即撤销已经签发的云端地址。停用会员或下架课程后，后续取址会被拒绝；既有地址在签名期限内仍可能有效。没有 CDN 时使用私有存储签名地址；不要把存储桶改为公开。上线前必须核对小程序合法 request/download 域名和实际播放域名、HTTPS，以及目标网络下的播放情况。

新增后台区域复用现有主题变量、抽屉、按钮和响应式布局，不改变皮肤包格式，不增加皮肤预览页。已导入的森林绿和橙光浅色 V1.3 不需要重新制作 ZIP。

## 接口

| 路径（均以 `/api` 开头） | 方法 | 用途 |
| --- | --- | --- |
| `/admin/vod/configuration` | GET | 非敏感配置和绑定状态 |
| `/admin/vod/initialize` | POST | 检查云配置并绑定／恢复本环境操作 |
| `/admin/vod/recordings?start=&end=&page=` | GET | 最多 31 天，时间戳为秒，每页 20 条 |
| `/admin/vod/recordings/{id}/files` | GET | 可导入录制文件和 TXT 是否存在 |
| `/admin/vod/imports` | POST | `{recordId,fileId}`，幂等导入 |
| `/admin/vod/imports?page=` | GET | 每页 20 条任务 |
| `/admin/vod/imports/{id}` | GET | 单个任务状态 |
| `/admin/vod/imports/{id}/{pause,resume,retry,cancel}` | POST | `{version}` |
| `/admin/vod/imports/{id}/retry-transcript` | POST | 重试内部资料 |
| `/admin/vod/assets?page=&ready=` | GET | 本环境资源，`ready=true` 仅返回可关联课程的资源 |
| `/admin/vod/assets/{id}/playback` | POST | 管理员短效预览地址 |
| `/admin/vod/assets/{id}/transcript?download=` | GET | 内部纯文本，无公开文件地址 |
| `/admin/vod/assets/{id}` | DELETE | 仅本环境未引用资源，先校验云端归属 |
| `/vod/callback` | POST | 可选 VOD HTTP 回调，独立验证签名、时间及重复事件 |

回调只唤醒状态查询，不凭回调直接把视频发布。默认轮询不依赖回调。需要回调时，部署后分别使用测试、生产的完整 HTTPS URL 和对应 AuthKey，确认阿里云实际回调测试成功后再启用。

## 备份、发布与回滚

新增 Flyway `V16__vod_imports.sql`，不能改写已在线执行的迁移。应用备份格式升至 2.9，包含环境绑定、资产、任务、分片和事件；文件字节需要随媒体目录单独备份。跨环境备份恢复会被拒绝，不能将生产 VOD 引用恢复到测试后继续操作同一批云资源。

恢复完成后，活动导入任务暂停，VOD 写操作保持关闭。先检查媒体目录、中转文件、环境与云端归属，再通过后台核对启用。已发布视频不因任务暂停被重新上传。备份恢复不创建、不恢复已被控制台删除的云视频。

发布建议：保留当前应用与数据库备份 → 更新配置并先关闭 worker → 部署带 V16 的后端和后台 → 核对环境及分类 → 验证签名播放 → 开启 worker → 验证一个测试导入 → 发布匹配的小程序版本。测试与生产使用相同代码，只改变环境配置。

需要紧急停止导入时可关闭 worker；需要关闭整个 VOD 功能时关闭 `VOD_ENABLED`，此时 VOD 播放也停止。回到旧应用必须使用匹配的数据库与媒体目录快照，不能直接运行旧应用读取新结构，也不能通过删除云端资源来代替回滚。

## 验证入口

- `VodRulesTest`：签名互操作、下载地址规则和腾讯请求参数。
- `VodIntegrationTest`：隔离 MySQL 内完整任务、并发幂等、暂停／恢复、环境隔离、云端归属、内部 TXT、失败重试和恢复暂停。
- `VodCloudLiveTest`：仅 `GCW_VOD_LIVE=true` 运行，使用指定小型测试视频，真实创建测试 VOD 资源、刷新凭据、分片上传和转码；有实际云费用，默认跳过。
- `MeetingCloudLiveTest`：仅 `GCW_MEETING_LIVE=true` 运行，真实只读录像查询、文件大小和 TXT 拉取；默认跳过。
- 小程序 `vod-playback.test.cjs` 和 `vod-course-detail.test.cjs`：统一播放描述、下载开关、回退、旧请求和计时器清理。

本次验收数据、脚本和截图在 `D:\ai-temp\growth-vod-implementation`，不属于部署文件。真实测试创建的云资源放在 `growth-test`，不作为正式课程使用。
