# 视频存储：同一套代码用于系统盘和挂载盘

两环境使用同一镜像、同一份 Compose，只有 .env 不同。宿主机目录通过 bind mount 映射到 /media，视频不保存在容器可写层。独立数据盘挂载与 Docker 目录映射是两件事：生产不需要前者，两环境都需要后者。

| 变量 | 测试环境 | 生产环境 |
|---|---|---|
| MEDIA_HOST_PATH | /mnt/vdb1/app/growth-club-workbuddy/media | /docker_data/growth-club-workbuddy/media |
| MEDIA_REQUIRE_SEPARATE_FILESYSTEM | true | false |
| MEDIA_VOLUME_ID | 保留现有值 | gcw-prod-system-disk |
| MEDIA_MIN_FREE_BYTES | 保留现有值，默认 21474836480 | 32212254720 |
| MEDIA_MIN_FREE_RATIO | 0.15 | 0.15 |
| MEDIA_MAX_BYTES | 2147483648 | 2147483648 |

MEDIA_ENABLED 在准备完成后启用，测试保留当前状态。MEDIA_VOLUME_ID 是与 .volume-id 比较的目录标识，不是程序自动获取的磁盘 UUID。现有目录和标识不重建、不覆盖。

## 首次准备

以下仅是生产首次准备示例，需要服务器变更授权。先确认目标路径，不对已有目录运行覆盖操作。测试环境必须先确认 /mnt/vdb1 的数据盘挂载成功，才能准备目录。

~~~bash
media_dir=/docker_data/growth-club-workbuddy/media
sudo mkdir -p "$media_dir"/staging/uploads "$media_dir"/staging/assembly \
  "$media_dir"/blobs "$media_dir"/derived "$media_dir"/nginx-buffer
sudo chown 1001:1001 "$media_dir" "$media_dir"/staging \
  "$media_dir"/staging/uploads "$media_dir"/staging/assembly "$media_dir"/blobs "$media_dir"/derived
sudo chmod 755 "$media_dir" "$media_dir"/staging "$media_dir"/staging/uploads \
  "$media_dir"/staging/assembly "$media_dir"/blobs "$media_dir"/derived
sudo chown 101:101 "$media_dir"/nginx-buffer
sudo chmod 700 "$media_dir"/nginx-buffer
# 仅在不存在标识文件时写入，绝不覆盖已有标识。
sudo sh -c 'set -C; printf "%s\n" gcw-prod-system-disk > "$1/.volume-id"' sh "$media_dir"
sudo chmod 644 "$media_dir"/.volume-id
~~~

路径的上级目录也需允许相关 UID 遍历。后端镜像运行 UID/GID 为 1001，Nginx worker 为 101；自定义容器用户、rootless/user-namespace Docker 需要先做额外权限评估。目录无需 chmod 777。

## 检查与启动

使用 Python 3.8+、支持本仓库格式的 Docker/Compose；在本机 Linux Docker 宿主机运行，不通过 Windows、远程 Docker context 或另一容器执行宿主机检查。

~~~bash
sudo python3 deploy/deploy.py check
sudo python3 deploy/deploy.py up
~~~

可用 --env-file .env.prod 或 --env-file .env.test 指定环境文件；默认 .env。运行 up 前必须已获部署授权。文件内容只交给 Compose 解析，不用 source .env 或 eval。

检查会验证 /media、Nginx 的只读 blobs 和缓冲目录映射，目录、符号链接、标识、UID 权限、只读文件系统、空闲空间，以及分片/合并/正式目录是否处于同一文件系统。即使上传尚未启用，Compose 所需目录也必须有效。

首次部署还需准备原上传卷：执行 `sudo python3 deploy/deploy.py init-upload-volume --apply`，将输出的 `LEGACY_BLOBS_HOST_PATH` 写入 `.env`。该命令仅创建缺失的卷和 blobs 目录，不迁移或删除已有文件。已有环境通过 `docker volume inspect growth_club_upload_data` 获取实际 Mountpoint，并设置为该目录下的 blobs。检查器核对卷的实际路径，不允许将整个上传目录配置成 Nginx 的只读目录。

挂载盘模式还比较宿主机媒体目录与 / 的设备号：两者相同即终止更新。容器内 overlay 与 bind mount 不同不能证明宿主机使用了独立数据盘，所以不能只依赖后端容器内检查。

up 在拉取应用镜像前检查一次，拉取后、更新容器前再检查一次；不执行 down、删除数据卷或清理视频。首次启动可能为数据库拉取尚未缓存的指定镜像；已有数据库不会由脚本主动 pull 更新。启动失败应根据错误检查，不能为通过检查而关闭测试环境的独立文件系统保护。

执行原始 docker compose up 或 Docker 自动重启会绕过宿主机部署前检查，必须遵守统一入口；运行期间后端仍校验 .volume-id、权限和空间。计划外卸载磁盘的故障行为需要在隔离环境验证，不能在正在使用的测试或生产盘上卸载。

## 空间与持久化

最低空闲空间为 max(MEDIA_MIN_FREE_BYTES, 文件系统容量 × MEDIA_MIN_FREE_RATIO)。应用还扣除数据库记录中的在途上传预留；新建任务预留约 文件大小 × 2 + 16MiB，避免分片、合并同时占用。部署前检查只检查磁盘底线，不连接数据库修改任务。

系统盘也承载 MySQL、Docker 和日志：30GiB 是生产初始保留值，不是独占配额。日志轮转与备份保留应持续管理，空间不足时暂停上传，不自动删除正式媒体。

数据库备份必须配套保存 MEDIA_HOST_PATH 媒体目录和原上传卷。新位置仍使用 local-media 存储 ID，单纯改变部署目录不改变 API、媒体记录或课程关联；不得在有媒体后直接切到空目录。恢复时按现有暂停上传/清理的流程操作。

旧上传实体使用 `LEGACY_BLOBS_HOST_PATH` 的只读 bind mount，不依赖 Docker 26 的 volume.subpath；Docker 23 / Compose 2.17 与较新环境使用同一份 Compose。不能将该路径指向整个上传目录。
