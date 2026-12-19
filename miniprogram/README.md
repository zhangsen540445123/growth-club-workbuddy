# 只管去做成长会 · 原生微信小程序

## 打开

1. 微信开发者工具导入本目录 `miniprogram/`。
2. 将 `project.private.config.json.example` 复制为 `project.private.config.json`，填写真实 AppID（不要提交仓库）。
3. 在 `config/env.js` 配置接口地址：
   - 开发：默认 `http://localhost:41000/api`，开发者工具中关闭“校验合法域名”。
   - 测试：`prodBaseUrl` 默认 `https://growth-club.940819.xyz/api`，该域名需加入微信公众平台 request 合法域名。
4. 后端 `.env` 填写 `WX_APPID`、`WX_APP_SECRET`，并与小程序项目 AppID 保持一致。小程序只使用真实微信登录，不再提供 mock 登录开关。

## 登录

首次点击「微信登录」：先弹出授权说明并调用 `wx.getUserProfile` 获取微信昵称/头像 → `wx.login` → 后端 `/auth/wechat/login` 保存微信资料并返回 pending token → 点击「授权手机号并认领会员」触发 `getPhoneNumber` → 后端按手机号匹配运营名册自动认领会员。

登录成功后，个人资料页支持点击头像使用 `chooseAvatar` 更新微信头像、通过 `type="nickname"` 输入微信昵称，并可通过 `getPhoneNumber` 重新授权手机号。

测试环境当前暂时沿用 time-manager 运行镜像使用的 AppID `wxd3578c75e67172b3`；后续拿到成长会独立 AppID 后，同时替换小程序 `project.config.json` 和后端 `.env` 的 AppID/Secret 即可。

## 页面

- `pages/index`：成长广场、月主题、公告、反馈、中央加号五项入口
- `pages/courses` / `pages/course-detail` / `pages/video`：12 月课程、作业、续播与完播
- `pages/qa`：本周答疑 / 伙伴问答 / 我的提问
- `pages/mine`：我的成长反馈、动态、成长收藏馆、消息通知
- `pages/profile`：头像昵称、五年后的信、愿景图、年度九宫格、周复盘历史
