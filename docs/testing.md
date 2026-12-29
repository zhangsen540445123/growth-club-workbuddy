# 测试说明

## 自动化检查

```bash
# 后端单元测试与打包
mvn -f backend/pom.xml test
mvn -f backend/pom.xml -DskipTests package

# 管理后台
cd admin-web && npm ci && npm run build

# 小程序静态校验
python3 - <<'PY'
import json, pathlib
for p in pathlib.Path('miniprogram').rglob('*.json'):
    json.loads(p.read_text(encoding='utf-8'))
print('OK')
PY
find miniprogram -name '*.js' -print0 | xargs -0 -n1 node --check

# Compose 配置校验
docker compose --env-file .env.example config --quiet
```

## 已验证范围（本次开发环境）

- Flyway V1/V2/V3 在本地 MySQL 8.4 空库成功重建；V3 为微信身份表增加昵称/头像字段。
- 管理员用户名密码登录、JWT、管理员状态接口、邀请码创建。
- 后端已移除 mock 登录；登录与手机号认领链路使用真实微信接口，开发环境联调需配置测试 AppID/Secret。当前前端微信登录不要求头像昵称或手机号，独立验证页才请求手机号；会员资料页仍支持 `chooseAvatar`、`type="nickname"` 与 `getPhoneNumber`。
- 课程查看/标记完成 + 生长值结算。
- 作业提交与同课程重复提交拦截、普通动态、答疑、周复盘草稿/提交、成长档案、昵称更新、通知已读。
- 管理后台状态、动态分页、课程统计、CSV 导出、JSON 2.0 备份导出。
- `npm run build` 通过；小程序 88 个文件 JSON 与全部 JS 语法通过。
- Compose 配置校验通过。

### 接口诊断日志

- 所有后端接口记录 `request_started` 和 `request_completed`，包含请求方法、路由模板、HTTP 状态、耗时及业务错误码。
- 每次请求生成服务端 `requestId`，响应头返回 `X-Request-ID`；日志前缀中的同一编号可用于关联请求、异常和微信调用。
- 400/401/403 等业务失败记录 WARN，500 和未处理异常记录 ERROR。安全拦截的请求也会记录。
- 微信调用区分 `login`、`stable_token` 和 `phone`，记录上游 HTTP 状态、微信 `errcode`、耗时、凭据缓存命中情况以及异常类型和调用栈。
- 微信 JSON 请求先缓冲再发送，携带准确的 `Content-Length`，避免上游拒绝 `Transfer-Encoding: chunked` 而返回 HTTP 412；传输测试覆盖获取凭据和获取手机号两个 POST 接口。
- 不记录请求体、响应体、查询参数、手机号、密码、授权 code、令牌或密钥。原始异常消息和微信 `errmsg` 可能包含这些值，因此不写入日志。
- 复现手机号问题后，按失败时间或响应头中的请求编号查找日志，首先检查 `wechat_call_rejected`、`wechat_call_failed` 和 `wechat_response_invalid`。
- 新增日志需要发布后端版本后才会生效；仅推送代码不会改变运行中的服务。

## 测试边界

- 微信登录联调以目标环境当前配置的 AppID/Secret 为准，不在测试中替换凭据；真机链路需在微信开发者工具/真机验证（接口与域名见 `miniprogram/README.md`）。
- 未执行真实服务器部署和 Nginx 外部网关配置，按用户授权约束仅做本地验证。
- 小程序视觉沿用既有色板/组件结构。本次公开浏览已进行真实微信开发者工具模拟器截图验收，范围见下文；未完成真机机型级验收或原会员页面的前后像素差异对比。

## 公开浏览回归

- 小程序/管理端 Node 测试：`node --test tests/miniprogram/*.test.cjs tests/admin/*.test.cjs tests/*.test.mjs`。
- 后端 `PublicContentServiceTest`、`PublicContentMapperTest`、`PublicContentSecurityTest`、`WechatPublicSessionTest`、`MemberFileAccessTest` 覆盖隔离、权限、发布、版本冲突及登录状态；备份相关测试同步覆盖 2.8。
- `PublicContentIntegrationTest` 使用 `GCW_PARITY_DB_URL`，仅接受隔离本机 `gcw_parity` 库。Spring 测试上下文执行完整 Flyway 迁移，测试事务回滚；数据库集成测试未启用时属于跳过，不能视作通过。禁止指向远程业务数据库。
- 桌面/手机浏览器可用本地拦截数据验证管理端编辑、预览、发布、冲突及图片；这种检查不替代真实 MySQL 联调和微信原生授权验收。
- 发布前真实微信验收与运营准备见[公开浏览与会员验证](public-browsing.md)。

### 本地验收记录（2026-12-30）

- 后端 Maven 测试共 263 项：110 项通过、153 项因隔离 MySQL 条件未启用而跳过，0 失败、0 错误；后端打包通过。跳过项包含公开内容数据库集成测试，不得作为迁移或数据库联调通过的证明。
- Node 回归 168 项通过；管理端生产构建通过；小程序 59 个 JS 语法检查、33 个 JSON 解析通过；`git diff --check` 通过。
- 管理端通过 Edge / Playwright 在 1440×1000、390×844 检查，保存 8 张原始截图。覆盖列表、手机编辑/图片/预览、草稿与线上快照隔离、发布、下架、版本冲突；无页面运行异常、无文档级横向溢出。
- 小程序使用真实微信开发者工具模拟器，逻辑设备为 iPhone 12/13 (Pro)、390×844，保存 21 张原始截图。覆盖匿名四标签、微信已登录未验证四标签、公开课程/答疑正文和图片、全部列表、搜索无结果、空课程、加号提示、独立验证、拒绝授权、手机号未匹配后继续浏览、下架详情及接口错误重试。
- 验收数据来自隔离本地 HTTP fixture / 浏览器请求拦截，未接远程接口和数据库，未在仓库加入种子内容。小程序验收副本仅将接口域名指向本机，其他源码与工作区一致；仓库 AppID 和环境域名未修改。
- 微信登录及手机号回调使用本地模拟；本轮公开浏览/受限身份路径未发出 `/member/**` 请求，模拟器未捕获运行异常。这不等于真实微信手机号能力、原生隐私弹窗或有效会员端到端验收通过。
- 截图发现并修复手机号未匹配时的重复说明，以及下架/接口错误时文字和重试按钮同排拥挤，补充模板与样式回归断言。截图、总览、验收报告和测试产物保留于本机临时目录，不提交仓库。
- 待发布前补验：隔离 MySQL 全量迁移与集成测试、真实微信隐私/登录/手机号授权、有效会员业务与文件访问、真机多机型；本轮未执行远程部署、数据库写入或 Git 提交推送。
