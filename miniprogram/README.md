# 只管去做成长会 · 原生微信小程序

## 打开

1. 微信开发者工具导入本目录 `miniprogram/`。
2. 将 `project.private.config.json.example` 复制为 `project.private.config.json`，填写真实 AppID（不要提交仓库）。
3. 在 `config/env.js` 配置接口地址：
   - 开发：默认 `http://localhost:41000/api`，开发者工具中关闭“校验合法域名”。
   - 生产：把 `prodBaseUrl` 改成已备案 HTTPS 域名 + `/api`，并在微信公众平台加入 request 合法域名。
4. 后端 `.env` 填写 `WX_APPID`、`WX_APP_SECRET`，生产设 `WX_MOCK_CODE_ENABLED=false`。

## 登录

首次点击「微信登录」：`wx.login` → 后端 `/auth/wechat/login` 返回 pending token → 点击手机号授权按钮触发 `getPhoneNumber` → 后端按手机号匹配运营名册自动认领会员。

开发阶段可在 `config/env.js` 将 `mockLogin` 设为 `true` 并使用 mock 手机号 `13800138000`（需要后台先创建同名 pending 名册）。

## 页面

- `pages/index`：成长广场、月主题、公告、反馈、中央加号五项入口
- `pages/courses` / `pages/course-detail` / `pages/video`：12 月课程、作业、续播与完播
- `pages/qa`：本周答疑 / 伙伴问答 / 我的提问
- `pages/mine`：我的成长反馈、动态、成长收藏馆、消息通知
- `pages/profile`：头像昵称、五年后的信、愿景图、年度九宫格、周复盘历史
