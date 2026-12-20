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
- 后端已移除 mock 登录；登录与手机号认领链路使用真实微信接口，开发环境联调需配置测试 AppID/Secret。前端登录前展示授权说明并调用 `wx.getUserProfile`，登录后个人资料页支持 `chooseAvatar`、`type="nickname"` 与 `getPhoneNumber`。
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

- 测试环境使用 time-manager 的 AppID/Secret 进行真实微信登录联调；真机链路需在微信开发者工具/真机验证（接口与域名见 `miniprogram/README.md`）。
- 未执行真实服务器部署和 Nginx 外部网关配置，按用户授权约束仅做本地验证。
- 小程序视觉按 V2.2 色板/组件结构实现，但未在真实微信开发者工具或真机上做机型级像素验收。
