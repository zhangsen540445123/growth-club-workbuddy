# 回滚说明

## 应用镜像回滚

Compose 使用镜像 tag 部署。保留上一版本 tag，回滚时将 `.env` 中：

```
BACKEND_IMAGE=ghcr.io/zhangsen540445123/growth-club-workbuddy-api:<上一版本或sha>
ADMIN_WEB_IMAGE=ghcr.io/zhangsen540445123/growth-club-workbuddy-admin-web:<上一版本或sha>
```

然后执行 `docker compose pull && docker compose up -d`。

## 数据库回滚

- Flyway 迁移为版本化脚本；发布前先备份 MySQL 卷或导出逻辑备份。
- 结构升级只允许向前兼容；不直接编辑已执行迁移文件。
- 如需恢复业务数据，使用后台 JSON 2.0 恢复流程；恢复前系统自动导出当前快照并要求二次确认。
- 不建议直接删除 `growth_club_mysql_data` 卷；仅在新部署空库重建时经确认后操作。

## 回滚检查

1. `GET /api/actuator/health` 返回 UP。
2. 管理员登录成功，`/admin/state` 正常返回。
3. 会员微信登录与既有用户身份仍可进入（真实 AppID 配置存在时）。
4. 后台恢复对账全部一致或差异有明确记录。
