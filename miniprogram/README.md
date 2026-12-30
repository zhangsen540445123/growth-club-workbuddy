# 只管去做成长会 · 原生微信小程序

## 打开

1. 微信开发者工具导入本目录 `miniprogram/`。
2. 将 `project.private.config.json.example` 复制为 `project.private.config.json`，填写真实 AppID（不要提交仓库）。
3. 在仓库根目录执行环境切换脚本：
   - 测试：`switch-miniapp-test.bat`，API 为 `https://growth-club.940819.xyz/api`。
   - 生产：`switch-miniapp-prod.bat`，API 为 `https://zgqzczh.com/api`。
   - 当前选择适用于开发、体验和正式包；微信包类型不再改变 API 地址。测试关闭开发工具域名校验，生产开启。
   - 执行 `node scripts/switch-miniapp-env.cjs --check` 校验，提交并推送相关代码后 GitHub Actions 构建服务镜像。小程序本身仍通过微信开发者工具上传发布。
4. 后端 `.env` 填写 `WX_APPID`、`WX_APP_SECRET`，并与小程序项目 AppID 保持一致。小程序只使用真实微信登录，不再提供 mock 登录开关。

## 登录

未登录即可完整浏览后台单独发布的公开图文课程和答疑。点击「我的 → 微信登录」仅完成 `wx.login` → `/auth/wechat/login`，不获取头像昵称或手机号，成功后保留当前页面。

用户主动进入「我的 → 验证会员身份」后，才可点击「授权手机号并验证」触发 `getPhoneNumber`；后端仍按原有名册匹配和有效性规则认领会员。取消授权、未匹配名册或会员受限均保留公开浏览。加号仅在微信已登录、手机号已验证且具有有效会员权限时恢复原色并可点击，其余状态置灰禁用；会员验证统一从“我的”进入。完整规则见[公开浏览与会员验证](../docs/public-browsing.md)。

登录成功后，个人资料页支持点击头像使用 `chooseAvatar` 更新微信头像、通过 `type="nickname"` 输入微信昵称，并可通过 `getPhoneNumber` 重新授权手机号。

当前测试环境 AppID 为 `wx12ee2e32f2933ba8`；小程序 `project.config.json` 与后端 `.env` 的 `WX_APPID` 必须保持一致，并配置该 AppID 对应的 `WX_APP_SECRET`。

## 页面

- `pages/index`：成长广场、月主题、公告、反馈、中央加号五项入口
- `pages/courses` / `pages/course-detail` / `pages/video`：12 月课程、作业、续播与完播
- `pages/qa`：本周答疑 / 伙伴问答 / 我的提问
- `pages/mine`：我的成长反馈、动态、成长收藏馆、消息通知
- `pages/profile`：头像昵称、五年后的信、愿景图、年度九宫格、周复盘历史
- `pages/public-list` / `pages/public-detail`：独立公开内容列表、搜索与完整图文详情
- `pages/member-verify`：主动微信登录、必要的原生隐私同意与手机号会员验证，不显示单独的隐私指引入口

## 原生分享

- 四个主页面通过右上角菜单发送给朋友；成长会、我的推荐小程序首页，课程、答疑推荐对应公开列表，不携带会员页面内容或个人参数。
- 公开内容列表及详情同时支持发送给朋友、分享到朋友圈。列表仅携带白名单类型，详情仅携带公开内容 ID；正文由接收方重新读取，下架后不可阅读。
- 详情加载成功前或加载失败时不开放分享。分享前后切换页面会重新校验发布状态，不使用会员截图或私人封面。
- 原生分享使用代码包内固定品牌封面，不需要 AppSecret、新接口、分享统计权限或后台配置。会员详情、视频、资料和验证页不新增分享入口。
- 朋友圈只能落到当前页面，因此仅在独立公开页面开放；不把“我的”或会员页面作为朋友圈落地页。
- 本地自动化可以校验回调、路由、菜单调用及页面截图；正式发送给朋友、朋友圈展示仍需上传新小程序包后用真机验收。本次不改变 AppID 或所选环境。
