# moxi-billing 后端基础底座

艾灸计费系统的后端基础底座（后台登录鉴权 + 小程序会员登录 + 数据库），基于
Spring Boot 3.2.5 / Java 17 / MyBatis-Plus / MySQL 8。

## 模块结构

| 模块 | 说明 |
|------|------|
| `moxi-common` | 统一响应 `Result`、错误码 `ErrorCode`、业务异常、全局异常处理 |
| `moxi-system` | 后台用户 `SysUser` / `UserDetailsService`（Spring Security 认证） |
| `moxi-member` | 会员 `Member`：openid 查找/新建、手机号绑定（乐观锁）、余额扣减 |
| `moxi-admin-api` | 后台接口（8081）：`POST /admin/auth/login`、JWT 鉴权、`/admin/profile/me` |
| `moxi-app-api` | 小程序接口（8082）：`POST /app/auth/login`、`POST /app/auth/{id}/bindPhone` |
| 其余模块 | order/pay/account/marketing/appointment/goods 为预留骨架 |

## 构建与测试

```bash
mvn clean test          # 全量编译 + 单元测试（6 个测试）
mvn clean package       # 打包出两个可执行 jar
```

## 数据库

建表脚本：`db/schema.sql`（6 张表 + 初始数据：门店/角色/admin 用户）。
初始后台账号：`admin` / `admin123`（密码用 `{noop}` 明文，生产必须改为 BCrypt）。

## 配置（环境变量覆盖）

两个应用都支持用环境变量覆盖默认配置，无需改 `application.yml`：

| 变量 | 说明 | 默认值 |
|------|------|--------|
| `DB_URL` | JDBC 连接串 | `jdbc:mysql://127.0.0.1:3306/moxi_billing?...` |
| `DB_USER` / `DB_PASSWORD` | 数据库账号 | `root` / `root` |
| `JWT_SECRET` | JWT 签名密钥（≥32 字节） | 本地开发默认值 |
| `WECHAT_APPID` / `WECHAT_SECRET` | 小程序凭证 | 占位值 |
| `WECHAT_MOCK_OPENID` | **本地联调桩**，设置后跳过真实微信 API | 空（走真实 API） |

## 本地启动

```bash
# 终端 1：后台
java -jar moxi-admin-api/target/moxi-admin-api-0.0.1-SNAPSHOT.jar

# 终端 2：小程序
java -jar moxi-app-api/target/moxi-app-api-0.0.1-SNAPSHOT.jar
# 无真实微信凭证时联调：WECHAT_MOCK_OPENID=test-openid java -jar ...
```

## 接口验收示例

```bash
# 后台登录 -> 返回 JWT
curl -X POST http://127.0.0.1:8081/admin/auth/login \
  -H 'Content-Type: application/json' -d '{"username":"admin","password":"admin123"}'

# 带 token 访问受保护接口
curl http://127.0.0.1:8081/admin/profile/me -H 'Authorization: Bearer <token>'

# 小程序登录（联调桩）-> 返回 token + memberId
curl -X POST http://127.0.0.1:8082/app/auth/login \
  -H 'Content-Type: application/json' -d '{"code":"test001"}'

# 绑定手机号
curl -X POST http://127.0.0.1:8082/app/auth/<memberId>/bindPhone \
  -H 'Content-Type: application/json' -d '{"phone":"13900001234"}'
```

## 重要说明

- `factoryBeanObjectType` 启动错误已通过父 pom 强制 `mybatis-spring 3.0.3` 解决
  （Spring Boot 3 / Spring 6 必须搭配 mybatis-spring 3.x）。
- 生产环境必须：改 admin 密码为 BCrypt、替换 `JWT_SECRET`、去掉 `WECHAT_MOCK_OPENID`、
  填入真实小程序凭证。
