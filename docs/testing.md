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

## 测试边界

- 测试环境使用 time-manager 的 AppID/Secret 进行真实微信登录联调；真机链路需在微信开发者工具/真机验证（接口与域名见 `miniprogram/README.md`）。
- 未执行真实服务器部署和 Nginx 外部网关配置，按用户授权约束仅做本地验证。
- 小程序视觉按 V2.2 色板/组件结构实现，但未在真实微信开发者工具或真机上做机型级像素验收。
