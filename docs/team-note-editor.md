# 团队笔记编辑器

入口：管理后台 → 动态与报喜 → 发布团队动态。

- 保留原有“强哥思考笔记”标签和团队署名。
- 正文工具栏支持正文、大标题、小标题、加粗、项目符号、编号列表、配图和清除格式。
- 粘贴富文本会保留基本段落与格式，移除来源网站的字体、颜色、脚本和外部嵌入。
- 配图可以上传，也可以粘贴剪贴板中的图片文件。外部网页图片链接不会自动转载，需要单独上传。
- 每篇最多 20 张图片，每张不超过 2 MB，支持 JPG、PNG、WebP、GIF。
- 图片上传和提交期间禁用提交按钮；发布失败时保留当前编辑内容。
- 编辑已有团队笔记使用同一编辑器；历史纯文本不会被当作 HTML 解释。

## 部署

后端新增 Flyway `V22__post_rich_text.sql`，为动态增加可空的 `body_html` 列。管理后台、后端和小程序需要配套更新。

后端只接受白名单排版和当前上传者或当前笔记已有的配图引用，保存时生成用于搜索与旧客户端的纯文本正文。配图沿用现有文件登录鉴权，不开放匿名访问。小程序使用富文本节点渲染，并通过带身份凭据的下载读取配图。

## 验证

- `node --test tests/miniprogram/post-rich-body.test.cjs`
- `mvn -B -f backend/pom.xml -Dtest=PostRichTextTest,TeamPostRichTextTest test`
- `tests/admin/post-editor.browser.cjs`：使用 Playwright 和本地管理后台，全部 API 使用测试数据拦截，不写入线上数据。
- `PostDiscoveryIntegrationTest` 包含数据库往返验证，需要隔离的 `GCW_PARITY_DB_URL` 测试库。
