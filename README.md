# growth-club-workbuddy

原「只管去做成长会」V2.2 会员 H5 / WorkBuddy 云端业务重构为独立前后端项目：

- `miniprogram/`：原生微信小程序会员端（原生导航栏、V2.2 森林绿视觉）
- `admin-web/`：Vue 3 + Vite 运营管理后台（`/admin/`）
- `backend/`：Spring Boot 3.4 + Java 21 + MyBatis Mapper + Flyway MySQL
- `docker-compose.yml`：独立 MySQL / Backend / Admin Web 三服务，入口 `41000`
- `.github/workflows/`：CI 与 GHCR 双架构镜像自动构建推送

## 快速开始

```bash
cp .env.example .env
# 修改 MYSQL_PASSWORD / MYSQL_ROOT_PASSWORD / JWT_SECRET / ADMIN_PASSWORD
# 按 docs/media-storage.md 准备媒体目录，配置系统盘或挂载盘模式
sudo python3 deploy/deploy.py check
sudo python3 deploy/deploy.py up
```

打开 `http://localhost:41000/admin/` 使用 `.env` 中配置的管理员用户名密码登录。小程序用微信开发者工具打开 `miniprogram/`，按 `miniprogram/README.md` 配置服务器域名与 AppID。

发布测试前执行 `switch-miniapp-test.bat`，发布生产前执行 `switch-miniapp-prod.bat`。检查差异后提交并推送到 main/master，GitHub Actions 会校验环境并构建两个服务镜像。脚本不自动提交、不修改服务器 `.env`，也不自动发布小程序。完整流程见[部署说明](docs/deployment.md)。

## 文档

- [架构设计](docs/architecture.md)
- [数据库设计](docs/database-design.md)
- [API 契约](docs/api-contract.md)
- [业务规则](docs/business-rules.md)
- [公开浏览与会员验证](docs/public-browsing.md)
- [UI 基线](docs/ui-baseline.md)
- [部署说明](docs/deployment.md)
- [视频存储与环境配置](docs/media-storage.md)
- [回滚说明](docs/rollback.md)
- [测试说明](docs/testing.md)

## 安全与凭据

`.env`、真实微信 AppID/Secret、正式 JWT 密钥和管理员密码均不要提交仓库。测试环境与生产环境使用各自的 `.env`，GitHub Actions 只负责构建并推送镜像，不自动 SSH 部署。
