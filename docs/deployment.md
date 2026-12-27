# 部署说明

## 测试 / 生产机

- 测试环境：`216.23.122.76`，入口端口 `41000`（已确认空闲），MySQL 宿主机端口 `33306`。
- 生产环境：`8.147.58.203`，入口端口 `41000`，MySQL 宿主机端口 `33306`。
- MySQL 端口可通过 `.env` 的 `MYSQL_PORT` 覆盖；数据库仅用于运维接入，请在防火墙/安全组限制来源 IP，不要向公网开放。
- 不修改 `time-manager` 的容器、网络、卷或 Nginx 配置。

## 部署步骤（需用户明确授权后执行）

1. 将 Compose、deploy 目录、.env 放到部署目录，按[视频存储部署说明](media-storage.md)准备目录与权限。
2. 在 `.env` 配置强密码：
   - `MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD`
   - `JWT_SECRET`（至少 32 字符）
   - `ADMIN_USERNAME`、`ADMIN_PASSWORD`
   - `WX_APPID`、`WX_APP_SECRET`（当前测试环境 AppID：`wx12ee2e32f2933ba8`，`WX_APP_SECRET` 必须填写该 AppID 对应的 AppSecret）
   - `APP_BASE_URL` 为外部公网域名
3. 登录 GHCR（若镜像为私有包）：`docker login ghcr.io`。
4. 在 Linux Docker 宿主机执行 `sudo python3 deploy/deploy.py check`，通过后执行 `sudo python3 deploy/deploy.py up`。统一入口先检查视频存储，再拉取应用镜像并更新服务；不会主动拉取更新 MySQL 镜像。不要再使用跳过检查的 down/pull/up 流程。
5. 首次启动 Flyway 自动执行全部增量迁移并创建初始管理员（仅在管理员不存在时）。新生产库对会员开放前执行 `python3 deploy/prepare-production-data.py` 预览，再添加 `--apply` 下架内置示例课程和公告。仅允许在尚无会员资料的库执行，保留全部记录。
6. MySQL 默认只绑定宿主机 `127.0.0.1:33306`，从服务器本机或 SSH 隧道访问。已有测试环境如需保留原连接方式，应在 `.env` 显式保留原 `MYSQL_BIND_IP`。修改端口映射后需执行 `docker compose up -d` 让 MySQL 容器重建；数据卷不会丢失。
7. 外部网关使用独立域名转发到服务器 `41000`；`/admin/` 由容器内 Nginx 提供，`/api/` 代理由容器内 Nginx 转发到后端。

## 小程序配置

- `miniprogram/config/env.js`：开发、体验版使用测试域名；微信 release 版本使用 `https://zgqzczh.com/api`。无法取得版本信息时回退测试环境。
- 将 `miniprogram/project.private.config.json.example` 复制为 `project.private.config.json` 并填真实 AppID（该文件已 gitignore）。
- 微信公众平台配置 request 合法域名，与 `APP_BASE_URL` / `prodBaseUrl` 一致。
- 小程序使用真实微信登录（`wx.login` + `getPhoneNumber`），无 mock 开关；`.env` 必须填写 `WX_APPID`、`WX_APP_SECRET`，且前端 AppID 与后端一致。

## CentOS 7 部署运行时

宿主机缺少 Python 3 时，使用 `deploy/install-python-runtime.sh /path/to/cpython-archive.tar.gz` 安装独立运行时，不替换 `/usr/bin/python`。安装包为 python-build-standalone 的 `20261215` 发布、`cpython-3.11.18+20261215-x86_64-unknown-linux-gnu-install_only.tar.gz`；脚本校验固定 SHA-256 后安装到 `/opt/gcw-runtime/python-3.11.18-20261215`，后续通过 `/opt/gcw-runtime/python3` 执行部署检查。
下载地址：`https://github.com/astral-sh/python-build-standalone/releases/download/20261215/cpython-3.11.18%2B20261215-x86_64-unknown-linux-gnu-install_only.tar.gz`。SHA-256：`ef9f5f57239a37e2b2cb0d8b46224e0d42726a6cf052eb66031674138bc35388`。

准备阶段先使用隔离目录验收，再安装正式位置。该运行时不随应用容器重建消失，操作系统 Python 和 yum 保持原状。

## GitHub Actions

- `ci.yml`：backend JDK21 Maven test、admin-web Node22 build、小程序 JSON/JS 静态校验、Compose 校验。
- `publish-images.yml`：main/master 推送或手动触发，按路径过滤构建 `linux/amd64,linux/arm64` 并推送：
  - `ghcr.io/zhangsen540445123/growth-club-workbuddy-api`
  - `ghcr.io/zhangsen540445123/growth-club-workbuddy-admin-web`
- 镜像 tag：版本号、`latest`、`sha-<7位>`；不自动 SSH 部署。

## 备份与恢复

后台「数据与设置」导出 JSON 2.0 快照；恢复前自动导出当前快照、展示逐表行数差异、二次确认，恢复后逐表对账。文件卷需另行备份（`growth_club_upload_data`）。

## 健康检查

- 后端：`GET /api/actuator/health`
- Admin 容器：`GET /health`
- MySQL：`mysqladmin ping`

测试机资源紧张时，后端首次启动可能持续数分钟。Compose 已将后端健康检查启动宽限延长到 **10 分钟（600s）**，并让 Admin 静态前端的启动不阻塞于后端 `healthy`；前端先启动后，后端就绪前访问 `/api/` 可能短暂返回 `502`。

重部署或后端重启后按以下顺序验证：

```bash
docker compose ps
curl -fsS http://127.0.0.1:41000/health
curl -fsS http://127.0.0.1:41000/api/actuator/health
curl -I https://<外部域名>/admin/
```

若 Admin 仍停留在 `Created`，只启动该容器，**不要执行 `docker compose down -v`**：

```bash
docker compose up -d growth-club-admin-web
```
# 环境文件行对齐

部署前先拉取最新代码，再将现有 .env 与同版本 .env.example 对齐。脚本只替换模板中对应行的值，保留原环境值、引号和变量引用；模板外变量、重复键或多行值会停止处理，避免静默丢配置。

```sh
python3 deploy/align_env.py
python3 deploy/align_env.py --apply --backup /path/to/private-backup/growth.env
python3 deploy/deploy.py check
python3 deploy/deploy.py up
```

未带 --apply 只检查，需要调整时退出码为 1。写入前强制创建未存在的备份，备份含凭据，不得提交。新变量使用模板默认值，部署前按环境复核，尤其是镜像、域名、媒体路径和内存参数。已有配置值不会自动改成生产默认值。发布时固定 GitHub Actions 生成的镜像 digest，并保留旧镜像及数据库、媒体备份用于回退。
