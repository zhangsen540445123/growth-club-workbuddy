# 整套皮肤管理

## 使用

后台「外观与皮肤」管理小程序和后台共用的主题。默认保持森林绿原版；橙光浅色 V1.3 是随代码提供的基础预设。只有拥有 `manage_appearance` 权限的员工可以操作，管理员默认拥有该权限。

每行「启用／发布」后提供「删除」。未启用的自建、复制或导入主题，无论草稿还是已发布版本，都可确认后删除；操作不可撤销。当前启用项需先切换，森林绿和橙光内置模板不能删除。删除上一版时同步清空上一版引用，不改变当前皮肤或版本号。删除仅移除主题及其图片关联，保留文件记录和共享实体，不影响复制出的其他主题。删除、启用共用配置行锁，并校验主题版本，防止并发操作删除刚启用的主题；删除记录写入操作日志。

新建、复制或导入得到草稿。草稿支持配色、受控字号/行高/留白/圆角调整和单张图片替换。「发布」仅校验并锁定保存版本，不改变当前皮肤；发布后的版本仍可单独预览。已发布项在列表右侧显示「启用」，当前项显示「已启用」并禁用按钮，同时名称保留「（当前启用）」。启用时重新校验已保存版本及图片，原子切换两端主题。并发修改或其他管理员先切换主题会返回 409，不覆盖当前版本。已发布主题不可修改，复制为草稿后再调整；原版和上一版也从列表单独启用。

后台以无脚本的 sandbox iframe 隔离展示两端的代表性场景，包括首页、课程、视频上传状态、答疑、资料、当前徽章目录、年度目标、成长档案、教练/小组、通知弹层和登录，以及空数据、错误、加载状态。预览不是可执行业务的第二套后台，也不会替换真实业务页面或访问真实会员资料。真正页面仍需逐页回归。徽章预览沿用当前启用的徽章图片目录；换肤不改变徽章图片、尺寸、解锁条件或获得记录。

移动端将编辑和预览分为两种工作区，按钮保留至少 44px 热区；后台管理页继续使用原导航、抽屉、表单与权限方式。

预览固定为上述代表页面，不自动扫描或收录新增业务页面。答疑示例覆盖开放、本人已提交、即将直播、整理中和内容更新，SPAH 表单单独展示，后台示例覆盖期次与回答审核。示例使用虚构数据，与线上当前期次无关。答疑卡片和表单的两端样式副本由自动测试校验一致，降低预览与真实控件之间的偏差。

## ZIP 规范 V1

根目录必须直接包含 `theme.json`，不能额外套一层文件夹。ZIP 仅允许该 JSON、`assets/` 和 `previews/` 中明确声明的 PNG/JPEG，不接收 CSS、JavaScript、HTML、SVG、外链、字体、嵌套压缩包和其他未知文件。目录条目不作为资源导入。

```text
theme.json
assets/member-heroTree.png
assets/member-growthGift.png
previews/member.png            # 可选
previews/admin.jpg             # 可选
```

```json
{
  "schemaVersion": 1,
  "name": "橙光浅色 V1.3",
  "description": "成长会橙光浅色主题",
  "basePreset": "orange-light-v1.3",
  "tokens": {
    "brand": "#EE7421",
    "bg": "#FCFAF7"
  },
  "styles": {
    "member": {"bodyFontSize": 16, "bodyLineHeight": 1.75},
    "admin": {"sidebarWidth": 210}
  },
  "assets": {
    "member.heroTree": "assets/member-heroTree.png",
    "member.growthGift": "assets/member-growthGift.png"
  },
  "previews": {}
}
```

`basePreset` 当前支持 `forest-original-v1` 和 `orange-light-v1.3`。遗漏的已知字段继承预设值；未知字段、槽位或更新版本的规范明确拒绝，避免看似导入成功却丢失内容。完整色值、数值范围和步长以 `backend/src/main/resources/appearance/contract.json` 为准。客户端有同一份生成副本，自动测试校验一致性。

颜色只接收 `#RRGGBB`。ZIP 最大 50MiB、200 条目、实际解压总字节 100MiB；JSON 最大 128KiB；单图最大 10MiB、每边不超过 4096px。主题槽位图片至少 64px，宽高比与槽位误差最多 3%。实际图片格式必须与扩展名一致，必须可解码。树形插画比例 360:390，在「我的成长档案」使用；首页紧凑月度卡按原型使用箭头。盲盒礼盒比例 300:300。导出会包含继承的预设图片，避免将来预设资源变化影响已导出的 ZIP。

独立徽章 ZIP 继续按 `docs/badge-themes.md` 管理，不能作为整套皮肤 ZIP 导入。整套皮肤不能注入徽章图或改写业务数据。

## 运行时与后续页面

后端 `GET /api/appearance/active` 无需登录，只返回当前公开主题；ETag 支持 304。主题启用在一个数据库事务中更新版本与当前/上一版引用；独立发布不更新当前配置。两端启动、回到前台及定时检查主题；小程序下拉刷新也会主动检查。正常前台轮询间隔 60 秒，不是推送，已打开且无交互的客户端不会瞬时切换。主题图片和图标图集先全部预载，成功后整体替换；网络、图片或格式错误时保留最后可用主题，首次无缓存时使用森林绿。小程序主题检查请求超时 5 秒、图片预载超时 5 秒，不阻塞登录。

小程序每个 Page/Component（包括自定义 tabbar）接入 `miniprogram/behaviors/appearance.js`。根节点绑定 `themeStyle` 和对应预设类，独立组件在自己的根节点接入。`styles/base.wxss` 使用语义变量与旧样式 fallback；原生控件属性、Canvas、图标和静态插画也必须用相同主题数据。业务数据和授权令牌不写入主题缓存。

```js
Page({behaviors:[require('../../behaviors/appearance')],data:{}});
```

```xml
<view style="{{themeStyle}}" class="{{themePreset==='orange-light-v1.3'?'theme-orange':''}} safe-page">
  <button class="ui-button primary">保存</button>
</view>
```

后台从应用根节点接入 `admin-web/src/appearance.js`，CSS 自定义属性自然传递到新路由、抽屉与弹层。新页面优先复用已有样式；新增自定义样式用 `--gcw-brand/title/body/meta/line/side/link` 等语义变量，不增加固定绿色或橙色。后端、后台及小程序规范/core 副本必须同步，`tests/miniprogram/appearance.test.cjs` 会检查副本、行为注册、重复 behaviors 属性和已知旧颜色硬编码。该检查不能替代新组件的人工截图验收。

新页面仅使用现有语义变量时，既有 ZIP 无需变更即可继承；需要新语义字段或槽位时先扩展规范和预设默认值，并同步客户端。旧规范包可省略新字段，由预设补齐；新规范不应在旧客户端中静默丢失字段。发生不兼容结构变化时提升 schema/engine 版本并协调两端升级。任意新页面不会自动获得正确的业务 DOM、语义色和响应式布局，开发者仍要遵循上述接入规则。

新增、修改或删除业务页面不改变 ZIP 的页面清单，因为皮肤包本来就不保存页面模板。导入、导出和「标准模板」按当前 V1 规范处理配色、受控样式及图片；「标准模板」下载内置橙光预设的完整导出包。此次答疑调整复用现有变量，没有增加字段、图片槽位或升级规范，已上传的森林绿和橙光主题无需重新上传。

## 接口

| 方法与路径（`/api` 前缀） | 作用 |
| --- | --- |
| `GET /appearance/active` | 公开的当前主题快照 |
| `GET /appearance/builtin/{preset}/{slot}.png` | 内置主题图片 |
| `GET /appearance/icons/{colors}.png` | 受控 PNG 图标图集 |
| `GET /admin/appearance/themes` | 主题列表、当前/上一版、规范、当前徽章预览目录 |
| `POST /admin/appearance/themes` | `name`、`copyFrom` 新建/复制 |
| `GET /admin/appearance/themes/{id}` | 草稿或发布版本详情 |
| `PUT /admin/appearance/themes/{id}` | `revision`、`definition` 完整保存草稿 |
| `DELETE /admin/appearance/themes/{id}?revision={revision}` | 确认后删除未启用的非内置主题，清理所属图片关联，保留共享文件 |
| `POST /admin/appearance/themes/import-preview` | multipart `file` 只读解析/校验 ZIP |
| `POST /admin/appearance/themes/import` | multipart `file` 导入为草稿 |
| `POST /admin/appearance/themes/{id}/images` | multipart `file/slot/revision` 替换槽位图片 |
| `GET /admin/appearance/themes/{id}/export` | 下载标准 ZIP |
| `POST /admin/appearance/themes/{id}/preview` | `revision` 校验并获得 `previewHash/previewRevision` |
| `POST /admin/appearance/themes/{id}/publish` | `revision` 校验并发布，幂等且不切换当前皮肤 |
| `POST /admin/appearance/themes/{id}/activate` | 仅已发布版本，`revision/previewHash/activeVersion` 原子启用 |

管理接口统一检查 `manage_appearance`。通用配置接口不允许直接写 `_appearance`。图标接口只接受固定数量的六位颜色，不执行外部矢量内容。

## 存储、备份与发布

Flyway V12 新增 `gcw_appearance_themes` 和 `gcw_appearance_images`，不修改已有迁移。图片沿用 `gcw_files/gcw_file_blobs` 的内容去重与文件卷，不创建第二套实体存储；主题恢复、失败或替换不直接删除共享实体。导入和单图上传用 READ COMMITTED，以便读取独立存储事务已经提交的文件记录。

JSON 备份版本升至 2.6，新增两张皮肤表。先恢复实体/文件，再恢复主题及主题图片；旧备份重建森林绿配置。恢复会作废预览许可并更新公开主题版本，促使客户端重新获取。JSON 不包含图片字节，完整备份必须另含上传卷。

首次发布先备份数据库和上传卷，再发布含 V12 的后端、后台与小程序。新增页面和图标角色需匹配客户端版本。回滚默认先在产品内恢复原版或上一主题，不删元数据或共享文件；应用降级前评估 2.6 备份格式和 V12，不让旧应用导入 2.6 备份。

## 验收约束

对附件 `成长会-橙光浅色V1.3-样图与接入件` 的 `theme.css`、`theme.map.css`、换肤说明和两张基准图逐项检查：背景、月卡、侧栏、标签、状态、链接、按钮、表格、头像、回复区、底栏、弹层、表单、进度、树形插画、礼盒、彩屑和原生控件。原型未覆盖的现有功能（上传视频、续播、长图分享、九宫格外部状态、教练/小组、徽章与皮肤管理）使用相同语义规则补齐，不为贴合静态样图删除业务入口。

真实后台逐页检查 320/375/390/430/768/1024/1240/1280/1440px，关键抽屉再单独检查。小程序按同一官方模拟器截图，允许设备和截图尺寸不同，对照组件布局与主题效果；截图数据、平台状态栏与微信胶囊不作为像素相等条件。后台预览的 320/375/390/430 画布属于浏览器预览，不能冒充四种真实手机模拟器。徽章原图及尺寸独立于皮肤验收。

自动测试覆盖 ZIP/图片校验、权限、并发、版本冲突、导入导出往返、预览后启用、两端契约、缓存与原子预载、旧主题恢复、备份兼容及徽章尺寸。截图与报告保存在本机 `D:\ai-temp\appearance-theme-implementation`，不提交到仓库。真机、测试环境部署和业务全量性能测试不作为本次本地皮肤交付的已验证内容。
