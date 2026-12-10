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

---

# 一期业务模块（收银 → 核销闭环）

## 模块与依赖关系

```
moxi-common      Result / BusinessException / ErrorCode / MyBatis-Plus 配置
   ├── moxi-system     后台账号、角色
   ├── moxi-member     会员档案
   ├── moxi-goods      项目 / 卡项 / 商品 SKU / 库存
   ├── moxi-account    会员卡实例（次卡、储值卡）与流水
   ├── moxi-order      收银订单与明细
   ├── moxi-pay        支付单与回调幂等
   └── moxi-appointment 预约排班 + 到店核销
        ↓
moxi-admin-api (8081) / moxi-app-api (8082)
```

## 数据表（共 25 张）

新增：`acc_member_card`、`acc_transaction`、`mbr_level`、`mbr_points_log`、
`ord_order`、`ord_order_item`、`pay_payment`、`pay_callback_log`、
`app_appointment`、`app_checkout`。

执行 `db/schema.sql` 即可（全部 `CREATE TABLE IF NOT EXISTS` + `INSERT IGNORE`，可重复跑）。

## 关键设计

**1. 金额只信服务端**
下单时项目/卡项/商品单价从数据库取，只有请求显式带 `price`（收银员改价）才采用。
应付 = 总额 − 折扣，且下限为 0。

**2. 并发安全用条件更新，不用先查后改**
```sql
-- 扣次：次数够且卡生效才会更新成功
UPDATE acc_member_card SET remaining_times = remaining_times - #{times},
       status = CASE WHEN remaining_times - #{times} <= 0 THEN 2 ELSE status END
 WHERE id = #{id} AND status = 1 AND remaining_times >= #{times}
```
影响行数为 0 即失败并抛业务异常。库存、余额、订单状态流转同理。

**3. 支付回调幂等双保险**
- `pay_callback_log` 的 `UNIQUE (pay_type, transaction_id)` 挡住重复回调；
- 支付单 `UPDATE ... WHERE status = 0` 挡住并发重复推进。
两层都命中时返回 `false`，不重复推进订单。

**4. 核销是一个跨模块事务**
`CheckoutServiceImpl.checkout()` 在一个 `@Transactional` 内依次：扣卡次数 → 扣耗材库存 → 关闭预约。
任一步抛异常整体回滚。实测库存不足时次数不会被扣。

**5. 撤销核销不删数据**
原核销单置 `status=2` 保留审计，同时用 `restoreTimes` 补回次数并写 `ADJUST` 流水。

## 接口清单（admin-api，均需 JWT）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/admin/catalog/projects` | 在售项目 |
| GET | `/admin/catalog/cards` | 在售卡项 |
| GET | `/admin/catalog/skus?storeId=1` | 商品 + 可用库存 |
| GET | `/admin/catalog/projects/{id}/materials` | 项目耗材 |
| POST | `/admin/cashier/orders` | 下单 |
| POST | `/admin/cashier/orders/{id}/pay?payType=WECHAT` | 发起支付 |
| POST | `/admin/cashier/orders/{id}/confirm-offline?payType=CASH&amount=256` | 线下收款确认 |
| POST | `/admin/cashier/orders/{id}/refund?amount=100` | 退款 |
| POST | `/admin/checkout` | 核销（扣次 + 扣耗材 + 关预约） |
| POST | `/admin/checkout/{id}/revoke` | 撤销核销，body `{"reason":"..."}` |
| GET | `/admin/appointments?date=2026-12-11` | 排班视图 |
| POST | `/admin/appointments` | 代客预约 |
| POST | `/admin/appointments/{id}/confirm\|arrive\|no-show` | 状态流转 |
| POST | `/admin/appointments/{id}/cancel` | 取消，body `{"reason":"..."}` |
| GET | `/admin/member-cards/members/{memberId}` | 会员持卡 |
| POST | `/admin/member-cards/members/{memberId}/open?cardId=1&paidAmount=1080` | 开卡 |
| POST | `/admin/member-cards/{id}/deposit?amount=500` | 充值 |
| POST | `/admin/member-cards/{id}/consume?amount=100` | 余额消费 |

## 已实测的端到端流程

```
登录 → 下单 256 元（艾灸 2 次）→ 现金确认 → 重复确认返回 advanced=false（幂等）
开卡（10 次卡）→ 预约 12-11 10:00 → 同技师 10:30 再约被拒
确认 → 到店 → 核销（扣 1 次 + 耗材 2 支）
结果：次数 10→9、库存 100→98、预约状态→3（已完成）
库存不足核销：抛错且次数/库存均未变（事务回滚）
撤销核销：次数 9→10，流水 ADJUST
```

## 测试

`mvn test` — 64 个用例全绿。覆盖：定价防篡改、折扣下限、次数/余额不足、
支付回调重复与并发、预约冲突、核销跨模块一致性、撤销回滚。

## 下一步（二期）

- 提成与业绩统计（`sys_user` 已有角色，缺 commission 表）
- 小程序端：预约、卡包、消费记录查询接口
- 消息推送（预约提醒、次卡到期）
- 报表：日结、项目销量、库存周转
