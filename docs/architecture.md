# 架构设计

## 运行架构

```
微信小程序 ──HTTPS /api──┐
                         ├── growth-club-admin-web (Nginx :41000)
运营后台 Vue 3 ──/admin/─┘        ├── /admin/  SPA 回退
                                 └── /api/ → growth-club-backend:8080
                                                    ├── Java 21 / Spring Boot 3.4
                                                    ├── MyBatis Mapper + MySQL 8.4
                                                    └── 本地卷 /upload（可替换对象存储）
```

- 三个服务：`growth-club-mysql`、`growth-club-backend`、`growth-club-admin-web`，独立网络 `growth-club-network`。
- 独立卷：`growth_club_mysql_data`、`growth_club_upload_data`，不修改 `time-manager` 的网络、容器、卷或 Nginx。
- 对外只需暴露 `ENTRY_PORT=41000`；外部网关/域名转发到该端口即可。
- 存储通过 `StorageService` 抽象，当前实现为 `LocalStorageService`；生产可新增 COS 实现而不改会员 API。
- 小程序只持公开配置和 JWT；所有计分、权限、可见性、真实事件校验均在服务端。

## 后端分层

- `auth/`：微信登录、getPhoneNumber 认领、管理员用户名密码登录、BCrypt、JWT。
- `member/`：会员端接口，只信任 JWT 中的用户 ID。
- `admin/`：运营后台接口，角色权限在服务端二次校验并写 `gcw_audit_logs`。
- `service/`：`MemberService`、`AdminService`、`GrowthService`、`AuditService`。
- `mapper/`：MyBatis Mapper，全部使用参数绑定，不拼接用户输入。
- `storage/`：文件上传、受控访问与随机 key 路径。
- `db/migration/`：Flyway `V1__init_schema.sql`、`V2__seed_data.sql`。

## 关键原则

1. 会员端 V2.2 视觉与交互不重设计，小程序为原生实现，搭配原生导航栏。
2. 业务计分由服务端 `GrowthService` 验证真实事件后按配置计算，`(user_id, kind, ref_id)` 幂等。
3. 同一课程只允许一份作业，服务层在事务内校验已有作业；同一周复盘只奖励一次。
4. 私人作业、复盘、答疑、反馈、通知按用户 ID 裁剪，员工按角色权限访问。
5. 后台 23 项权限沿用原矩阵，管理员固定全开；前端只做按钮体验，服务端始终校验。
