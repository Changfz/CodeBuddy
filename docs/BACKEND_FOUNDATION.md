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
| `moxi-app-api` | 小程序接口（8082）：`POST /app/auth/login`、`POST /app/auth/bindPhone`（会员号取自登录态） |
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
| `WECHAT_MOCK_PHONE` | **本地联调桩**，配合 `WECHAT_MOCK_OPENID`，手机号一键绑定固定返回该号码 | 空 |
| `MOXI_ALIPAY_ENABLED` | 是否启用支付宝当面付 | `false` |
| `MOXI_ALIPAY_APP_ID` | 支付宝应用 APPID | 空 |
| `MOXI_ALIPAY_PRIVATE_KEY` | 应用私钥（PKCS8，单行无头尾） | 空 |
| `MOXI_ALIPAY_PUBLIC_KEY` | **支付宝公钥**（不是应用公钥） | 空 |
| `MOXI_ALIPAY_GATEWAY` | 网关地址，正式环境换成 `openapi.alipay.com` | 沙箱网关 |
| `MOXI_ALIPAY_NOTIFY_URL` | 异步通知地址，必须是公网可达的 https | 空 |

## 本地启动

```bash
# 终端 1：后台
java -jar moxi-admin-api/target/moxi-admin-api-0.0.1-SNAPSHOT.jar

# 终端 2：小程序
java -jar moxi-app-api/target/moxi-app-api-0.0.1-SNAPSHOT.jar
# 无真实微信凭证时联调：WECHAT_MOCK_OPENID=test-openid java -jar ...
```

## 日志与排查

两个服务启动后会在**进程工作目录**（从仓库根用 `java -jar` 启动时就是仓库根）下生成 `logs/` 目录：

| 文件 | 内容 |
| --- | --- |
| `logs/moxi-admin.log` | 管理端全量日志（启动、接口访问、业务操作、异常） |
| `logs/moxi-admin-error.log` | 管理端仅 ERROR 级别，出问题时先看这个 |
| `logs/moxi-app.log` | 小程序端全量日志 |
| `logs/moxi-app-error.log` | 小程序端仅 ERROR 级别 |

- 按天 + 单文件 20MB 切分并压缩，保留 30 天、总量上限 1GB，不会无限增长。
- 日志目录可用环境变量 `LOG_DIR` 改，例如 `LOG_DIR=/var/log/moxi java -jar ...`。
- 控制台输出仍保留；`nohup ... > /tmp/admin.log 2>&1 &` 的老方式照旧能看到。
- 访问日志每行一条：`POST /admin/orders -> 200 (35ms) user=admin ip=127.0.0.1`，只覆盖 `/admin/**`、`/app/**`、`/pay/**` 接口，静态页面和资源不记录；要关闭在 `application.yml` 加 `moxi.access-log.enabled: false`。
- 关键业务动作另有中文业务日志：登录成功/失败、下单、支付回调、退款、充值、开卡、核销、积分变动、库存变动、提成计提/结算、预约状态变化、消息发送、定时任务汇总等。

常用查看命令（在仓库根执行）：

```bash
tail -f logs/moxi-admin.log            # 实时跟踪管理端
grep ' ERROR ' logs/moxi-admin.log     # 只看报错
grep 'WARN' logs/moxi-admin.log        # 只看业务拒绝/异常分支
tail -f logs/moxi-app.log              # 实时跟踪小程序端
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
curl -X POST http://127.0.0.1:8082/app/auth/bindPhone \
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
| GET | `/admin/appointments?storeId=1&date=2026-12-14` | 预约看板（含会员手机号） |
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

# 二期：提成、小程序、消息、报表

## 新增模块

| 模块 | 说明 |
|------|------|
| `moxi-marketing` | 提成规则/记录/结算、业绩汇总、经营报表（日结、项目销量、库存周转） |
| `moxi-message` | 站内信与提醒生成、待发扫描、发送通道扩展点 |

## 提成口径（重要）

| 场景 | 计提时机 | 基数 | 默认规则 |
|------|----------|------|----------|
| 项目（核销） | 核销完成 | 项目单价 × 次数 | 15% |
| 卡项（订单） | 收款成功 | 实收金额 | 8% |
| 商品（订单） | 收款成功 | 数量 × 单价 | 5 元/件（FIXED） |

- 项目提成只在核销时计提，不在下单时计提，避免同一笔业绩算两次。
- 规则匹配：`target_id` 精确匹配优先于通配（`target_id IS NULL`），其次按 `priority` 降序。
- 幂等：唯一键 `(biz_type, biz_no, staff_id, item_type, item_id)`；重复计提时捕获
  `DuplicateKeyException` 后回查返回，不会重复入账。
- 作废：撤销核销、订单全额退款会把提成置为 `status=2`（已作废），部分退款不调整
  （基数本就按实收计提）。
- 已结算的提成不可作废；结算单可撤销，撤销后记录回到未结算。

## 数据表（二期新增 4 张，三期前共 29 张）

| 表 | 说明 |
|----|------|
| `comm_rule` | 提成规则：业务类型、计提方式（RATE/FIXED）、比例/固定额、优先级、生效区间 |
| `comm_record` | 提成明细：计提对象、基数、比例、金额、结算单 id、状态（0 未结/1 已结/2 作废） |
| `comm_settlement` | 结算单：员工、区间、笔数、总额、状态 |
| `msg_notice` | 站内信：类型、标题、内容、通道、状态（0 待发/1 已发/2 失败/3 已读）、计划时间 |

升级已建库的环境：`mysql -u root -p moxi_billing < db/migration_v2_commission.sql`
（脚本用存储过程做幂等加列/改索引，可重复执行）。

## 接口清单（二期）

### 后台 `/admin`

| 方法 | 路径 | 说明 |
|------|------|------|
| GET/POST | `/commission/rules` | 规则列表 / 新建 |
| PUT/DELETE | `/commission/rules/{id}` | 修改 / 停用（不物理删除，历史提成需可追溯） |
| GET | `/commission/performance` | 员工业绩汇总，默认当月，可传 start/end/storeId |
| GET | `/commission/records` | 提成明细，可按 staffId/status/区间过滤 |
| GET/POST | `/commission/settlements` | 结算单列表 / 发起结算 |
| POST | `/commission/settlements/{id}/revoke` | 撤销结算 |
| GET | `/report/daily`、`/report/daily/range` | 日结 / 区间日结（逐天，便于画趋势） |
| GET | `/report/projects` | 项目销量 |
| GET | `/report/stock-turnover` | 库存周转天数 |
| POST | `/notices` | 手动发消息（重复会返回 400） |
| GET | `/notices/pending` | 待发队列 |
| POST | `/notices/generate` | 手动触发生成提醒 |
| POST | `/notices/dispatch` | 手动触发推送 |

### 小程序 `/app`（除登录与项目目录外均需 JWT）

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/catalog/projects` | 可预约项目（公开） |
| GET | `/member/me` | 我的资料（不含 openid） |
| POST | `/member/me/phone` | 绑定手机号 |
| POST | `/member/me/phone-wechat` | 微信一键绑定手机号（body: `code`，由后端调微信换号） |
| GET | `/cards`、`/cards/{id}` | 卡包 / 卡详情（越权返回 404） |
| GET | `/transactions` | 消费记录，limit 上限 200 |
| GET/POST | `/appointments` | 我的预约 / 发起预约 |
| POST | `/appointments/{id}/cancel` | 取消预约（越权 404） |
| GET | `/checkouts` | 到店消费记录 |
| GET | `/notices`、`/notices/unread-count` | 消息列表 / 未读数 |
| POST | `/notices/{id}/read` | 标记已读 |
| GET | `/home` | 首页聚合：会员卡概览、未读数、下次预约、快捷入口 |
| GET | `/catalog/goods/categories` | 商品分类（公开） |
| GET | `/catalog/goods?categoryId&keyword` | 商品列表（公开，带最低价与售罄标记） |
| GET | `/catalog/goods/{id}` | 商品详情（公开，带 SKU） |
| GET | `/catalog/cards` | 在售卡项（公开） |
| GET | `/catalog/recharge-rules` | 充值规则（公开） |
| GET | `/orders?status&limit&offset` | 我的订单，按 `member_id` 取 |
| POST | `/orders` | 自助下单（`itemType` = `GOODS`/`CARD`） |
| GET | `/orders/{id}` | 订单详情（越权 404） |
| POST | `/orders/{id}/pay-balance` | 储值余额支付 |

## 越权防护约定

- 小程序端所有涉及会员数据的接口，`memberId` 一律取自 JWT，不接受请求体传入；
  预约创建时即使前端传了 `memberId` 也会被覆盖为 token 里的值。
- 卡详情、预约取消等按 id 访问的接口，会比对 `memberId` 归属，不匹配统一返回
  404（不返回 403，避免暴露 id 是否存在）。
- 消息已读用 `WHERE id = ? AND member_id = ?` 的条件更新，越权时影响 0 行。

## 定时任务

| 任务 | 频率 | 说明 |
|------|------|------|
| `NoticeScheduler.dispatch` | 每分钟 | 扫描 `send_status=0` 且 `plan_time<=now` 的消息并推送 |
| `NoticeScheduler.generate` | 每小时 | 生成预约前一天提醒、次卡 7 天内到期提醒 |

推送采用「先抢占状态再发」：`markSent` 带 `AND send_status = 0` 条件，
多实例部署时抢不到的直接跳过，不会重复推送。未接入的通道（微信/短信）
保持待发状态，实现上线后自动补发。

## 二期实测记录（2026-12-10）

清空业务表后从零跑通全链路（会员1、技师李技师）：

```
① 下单（卡 1080 + 商品 174×1）→ 现金收款 1254
   自动开卡：卡包立刻出现「艾灸 10 次卡」1 张 / 10 次 / 面值 1080
   提成：CARD 1080 → 86.40（8%）、GOODS 174 → 15.00（5 元/件 × 3）
② 核销（艾灸调理 × 2 次，指定卡）
   卡 10 → 8 次；流水 CARD_CONSUME -2（before 10 / after 8）
   提成：PROJECT 256 → 38.40（15%）
   业绩汇总：3 笔、业绩 1510、提成 139.80
③ 小程序
   未登录访问 /app/cards → 403；/app/catalog/projects → 200
   卡包 1 张（剩余 8 次）、消费记录 2 条、到店记录 1 条
   预约传 memberId=999 → 落库 1、source=APP、10:00-11:00
   会员2 查会员1 的卡 → 404「卡不存在」
④ 消息
   生成：预约提醒 1 + 次卡到期 1；重复生成新增 0（唯一键幂等）
   推送后小程序可见、未读 1 条，标记已读后未读 0
⑤ 报表
   日结：1 单、收款 1254、净额 1254、开卡 1 张 1080
   项目销量：艾灸调理 1 次 256
   库存周转：期初 102、出库 4、结存 98、日均 0.4、周转 245 天
   缺省参数按当月；起止倒置 → 400「开始日期不能晚于结束日期」
   非法日期 → 400「请求参数不合法」（不再 500）
```

### 本轮修掉的三个缺陷

| 缺陷 | 现象 | 修法 |
|---|---|---|
| 收款不开卡 | 买了 1080 的次卡，卡包仍是空 | `OrderServiceImpl.markPaid` 内新增 `openCards`，按明细逐张开卡、金额按实收分摊 |
| 扣次不校验卡 | 只传 `deductTimes` 不传 `memberCardId`，次数没扣但业绩照算（资损） | `CheckoutServiceImpl.checkout` 前置校验：有次数必须有卡、次数非负；归属校验提前到扣次之前 |
| 报表参数 500 | 缺 `start/end` 或日期非法一律「系统错误」 | 报表区间缺省当月；`GlobalExceptionHandler` 增加缺参/类型错误/JSON 错误 → 400 |

## 测试

`mvn test` — **263 个用例全绿**（`@Test` 注解数与 surefire 报告一致）。

按模块：admin-api 90、appointment 40、pay 39、marketing 23、app-api 20、
order 15、account 13、message 12、goods 5、common 4、member 2。

二期新增：提成 17（比例/固定/无规则/幂等/结算/区间校验/并发回滚）、
小程序 20（越权、参数校验、伪造字段、limit 夹取）、消息 12（幂等、抢占、
失败记录、未接入通道）、报表 7（缺省区间、倒置、门店透传）、核销 12
（含扣次无卡、负次数、卡不存在）、订单 15（含开卡张数、重复回调不开卡）。

三期排班新增 16 个（见下）。

四期/五期新增 24 个：

| 测试类 | 数量 | 覆盖 |
|---|---|---|
| `ReportServiceTest` | 6 | 366 天边界（正好 366 放行、367 拒绝）、倒置、缺参、日均出库为 0 时周转天数留空、期初 = 期末 − 入 + 出 |
| `GlobalExceptionHandlerTest` | 4 | 静态资源 404 不再报 500、无 handler 404、方法不支持带方法名、业务异常保留自身 code |
| `MemberControllerTest` | 4 | 19 位数字不抛异常、limit 夹到 50、只透出 5 个安全字段 |
| `PayCheckoutControllerTest` | 12 | 二维码 PNG 出图、done 页查单、回跳不轻信、baseUrl 解析 |
| `CheckoutPropertiesTest` | 6 | 配置优先、留空回退、Host 推导 |

`MemberControllerTest` 里读 `lastSql` 要反射——MyBatis-Plus 的
`AbstractWrapper.lastSql` 是 `protected` 且无公开 getter，且单测环境没有
`TableInfo`，`getSqlSegment()` 会抛 `can not find lambda cache`。所以断言
「limit 50」只能走字段反射，不能走 SQL 片段。

## 三期：技师排班

### 数据表（共 30 张）

`app_schedule` —— 一行一个班次，**某天没有记录即视为休息**。

| 字段 | 说明 |
|---|---|
| `therapist_id` | 技师 `sys_user.id`（`role_code = 'THERAPIST'`） |
| `therapist_name` | 冗余存名字，**只从 `sys_user.real_name` 取**，不接受前端传 |
| `schedule_date` / `start_time` / `end_time` | 班次日期与起止 |
| `uk_schedule_shift` | `(therapist_id, schedule_date, start_time)` 唯一 |
| `idx_schedule_date` | `(store_id, schedule_date)` |

迁移脚本 `db/migration_v3_schedule.sql`（幂等，`CREATE TABLE IF NOT EXISTS`）。

### 接口清单

后台 `/admin/schedules`（均需 JWT）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/therapists` | 可排班技师列表（在岗 THERAPIST） |
| GET | `?storeId&date` | 某天全部班次 |
| GET | `/therapists/{id}?start&end` | 某技师区间班次（周视图） |
| POST | `/` | 建班次 |
| POST | `/batch` | 批量排班，返回 `{created, schedules}` |
| PUT | `/{id}` | 改班次 |
| DELETE | `/{id}` | 删班次 |
| GET | `/slots?storeId&date&therapistId&projectId` | 可预约时段 |

小程序 `/app/catalog`（公开，免登录）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/slots?storeId&date&projectId` | 可预约时段 |
| GET | `/therapists?storeId&date` | 当天有班的技师 |

### 可预约时段算法

1. 按班次切 15 分钟粒度（`SLOT_MINUTES`）的候选开始时间；
2. 只保留 `start + 项目时长 <= 班次结束` 的格子——跨下班的格子直接丢；
3. 与 `status IN (0,1,2)` 的预约做区间重叠判断，冲突的置 `available=false`、`reason="已被预约"`；
4. 不传 `therapistId` 时合并当天全部技师，按开始时间、技师 id 排序。

项目时长取 `prd_project.duration_min`，为空按 60 分钟（`DEFAULT_DURATION`）。

### 排班与预约的联动

`AppointmentServiceImpl.create` 在技师冲突校验**之前**先校验在班：
`inShift()` 查当天是否存在 `start_time <= 预约开始` 且 `end_time >= 预约结束` 的班次，
不在班直接抛「该技师此时段不在班」。所以休息日、下班后的预约都会被拦住。

`ScheduleServiceImpl.delete` 先查该班次上的未完成预约（`countConflict`），
有则拒绝：「该班次还有 N 个未完成预约，请先改约或取消」。

### 本轮修掉的缺陷

| 缺陷 | 现象 | 修法 |
|---|---|---|
| 改班次自冲突 | `PUT /admin/schedules/{id}` 永远报「该技师此时段已有班次」，班次根本改不了 | `ScheduleMapper.countOverlap` 增加 `excludeId` 参数（SQL 加 `AND id <> #{excludeId}`），`create` 传 `-1`、`update` 传自身 id |
| 小程序端缺 mapper 扫描 | app-api 启动失败：`No qualifying bean of type 'SysUserMapper'` | `AppApplication` 的 `@MapperScan` 补 `com.moxi.system.mapper`，pom 显式声明 `moxi-system` 依赖 |

### 三期实测记录（2026-12-10，本机 3306 + 8081/8082）

```
建班次：王技师 12-11 09:00-18:00 → 200，名字自动取「王技师」
重叠班次 10:00-12:00 → 400 该技师此时段已有班次
非技师排班（admin id=1）→ 400 该员工不是技师，不能排班
下班早于上班 → 400 下班时间必须晚于上班时间
可预约时段（艾灸 60 分钟，09:00-18:00）→ 33 格，09:00 ~ 17:00-18:00
预约 10:00 → 200 AP2026...，时段里 10:00 变 available=false / 已被预约
班次有未完成预约时删除 → 400 该班次还有 1 个未完成预约，请先改约或取消
休息日预约（12-20 无班次）→ 400 该技师此时段不在班
下班后预约（19:00）→ 400 该技师此时段不在班
批量排班 12-14~12-20 周一至周五 → 写入 5 条；重复执行 → 写入 0 条
改班次 10:00-20:00（修复后）→ 200，时段首格 10:00 末格 19:00 共 37 格
改班次仍拦真冲突（同技师 12:00-13:00）→ 400 该技师此时段已有班次
多技师同日合并 → 李技师 37 格 + 王技师 13 格 = 50 格
短项目（拔罐 30 分钟）→ 39 格，末格 19:30
小程序公开时段接口（免登录）→ 200
小程序当天有班技师 → [{name: 李技师, id: 2}]；无班日 → []
小程序会员登录 → 下单 11:00 → 200 AP2026...；11:00 变已被预约
小程序休息日下单 → 400 该技师此时段不在班
小程序重复时段下单 → 400 该技师此时段已有预约
```

## 四期：支付宝当面付 + 门店静态收款码

两条互补的收款路径，覆盖「顾客扫收银台的码」和「收银员扫顾客的付款码」两种门店场景。

### 数据表

无新增表。`pay_payment.pay_type` 增加一个取值 `QRCODE`（静态收款码人工确认），
`db/schema.sql:326` 的列注释已同步为 `WECHAT/ALIPAY/CASH/BALANCE/CARD/QRCODE`。

### 依赖

`com.alipay.sdk:alipay-sdk-java:4.40.1107.ALL`（`pom.xml` 统一管版本）。
选 `ALL` 分类器是因为它自带 gson 与 bouncycastle，避免和 Spring Boot 的依赖树打架。

### 配置

见上文环境变量表。**未配置时整个支付模块仍能正常启动**：
`AlipayProperties.usable()` = `enabled && appId/privateKey/alipayPublicKey 均非空`，
为假时不构造 `DefaultAlipayClient`，任何真实调用都会立刻抛
「支付宝支付未配置，请设置 MOXI_ALIPAY_APP_ID / 私钥 / 支付宝公钥」。

### 接口清单

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/admin/cashier/orders/{orderId}/pay-qr?payType=ALIPAY&amount=` | 下单拿二维码串，返回 `payNo/qrCode/payUrl/expireSeconds=300` |
| GET | `/pay/checkout/{payNo}` | 顾客付款页，**免 JWT** |
| GET | `/pay/checkout/{payNo}/done` | 付款结果页，先查单再报告，**免 JWT** |
| GET | `/pay/checkout/{payNo}/qr.png` | 付款页二维码图片，**免 JWT** |
| POST | `/admin/cashier/payments/{payNo}/sync` | 主动查单，回调没到或本地无公网时用 |
| POST | `/pay/notify/alipay` | 支付宝异步通知，**免 JWT**，靠 RSA2 验签 |
| POST | `/admin/cashier/orders/{orderId}/confirm-offline` | `payType` 白名单已含 `QRCODE` |

`/pay/notify/alipay` 必须返回纯文本 `success` / `failure`——
包成 `Result` JSON 会让支付宝判定失败并重试 8 次。`SecurityConfig.java:41` 已放行该路径。

### 回调处理的判定顺序

`PaymentServiceImpl.handleAlipayNotify` 按此顺序，任何一步不过都返回 `failure` 让支付宝重试：

1. RSA2 验签失败 → `failure`
2. 交易状态不是 `TRADE_SUCCESS`/`TRADE_FINISHED` → `success`（停止重试，但不推进订单）
3. 找不到对应支付单 → `failure`
4. **通知金额 ≠ 本地支付单金额 → `failure`**（防 1 分钱通知推进大额订单）
5. 以上都过 → `handleCallback("ALIPAY", ...)` 幂等推进，返回 `success`

`pay_callback_log` 的 `uk_callback_tx (pay_type, transaction_id)` 兜住重复通知。

### 两个刻意的设计选择

**`createQrPayment` 不加 `@Transactional`**：precreate 是外部 HTTP 调用，
不该占着数据库连接等网络。下单失败时保留 `PENDING` 支付单正好让顾客重扫时复用同一条。

**`syncFromAlipay` 加 `@Transactional`**：查单成功后要同时改支付单和订单，必须原子。
`trade_no` 缺失时用 `"QUERY-" + payNo` 当幂等键，保证重复查单不会重复推进。

### 本轮踩的坑

`AlipaySignature.rsaCheckV1(params, ...)` **会就地删除** `sign` 与 `sign_type` 两个键。
直接把 Controller 里 `Map.of(...)` 造出来的不可变 Map 传进去会抛 `UnsupportedOperationException`。
修法：先 `new HashMap<>(params)` 再验签，别把调用方的原始参数改坏。

### 测试

`mvn test` = **161 tests, 0 failures, 0 errors**（四期新增 22 个）：
`PaymentServiceTest` 18 个（含验签失败/金额不符/重复回调/已付幂等）、
`AlipayGatewayImplTest` 7 个（只测配置不全的快速失败与伪造签名必拒，真实网络留联调）、
`CashierControllerTest` 5 个、`PayNotifyControllerTest` 2 个。

### 四期实测记录（2026-12-10，本机 3306 + 8081）

沙箱应用已建好（网页/移动应用 APPID `9021000174620344`，绑定 PID `2088721123066305`，
系统默认密钥 + 公钥模式已启用），但应用私钥与支付宝公钥还没拿到。
为了先把回调链路验证到底，本地生成了一对临时 RSA 密钥冒充「应用私钥/支付宝公钥」，
用私钥按支付宝规则签名、再用同一公钥验签——验签、金额校验、幂等、状态推进全部覆盖。

```
未配置时 pay-qr            → 500 支付宝支付未配置，请设置 MOXI_ALIPAY_APP_ID / 私钥 / 支付宝公钥
未配置时 sync              → 404 支付单不存在（先查单再判断，不会误报配置问题）
下单 128.00 项目单          → 200 MO202612101508274766
pay?payType=ALIPAY        → 200 MP202612101508319685 待支付
pay-qr（假密钥真连沙箱）     → 500 支付宝下单异常：504 Gateway Time-out
sync（假密钥）              → advanced=false，日志显示「当前配置的支付宝公钥为应用公钥」
带正确签名的 TRADE_SUCCESS  → success，订单 status 0→1、paidAmount 128.00、payTime 写入
重复同一 trade_no 回调       → success（幂等，未重复累加）
金额 0.01 的回调            → failure（拦截，订单金额不变）
WAIT_BUYER_PAY 回调        → success 但不推进（停止重试、状态不动）
伪造签名                    → failure
不存在的 out_trade_no       → failure
QRCODE 离线确认 88.00      → advanced=true，订单变已支付
ALIPAY 走 confirm-offline  → 400 该支付方式需走第三方回调确认
日结 2026-12-10            → alipayAmount=128.00、qrCodeAmount=88.00（两列分开对账）
```

注意 `pay-qr` 那次 504 说明**沙箱网关本身此刻不可用**（不是代码问题），
真实联调时若仍 504，先用 `curl https://openapi-sandbox.dl.alipaydev.com/gateway.do` 探一下网络。

### 真实沙箱联调已通过（2026-12-10 15:30）

密钥已配齐（应用私钥 1624 字符 + 支付宝公钥 392 字符，用 `scripts/alipay-finish.sh` 写入
`.env.alipay`，权限 600 且已 gitignore）：

```
POST /admin/cashier/orders            → 200 MO202612101530238348（0.01 元）
POST .../orders/{id}/pay-qr          → 200 qrCode=https://qr.alipay.com/bax01302dgxxbzdgnrtq0037
                                       payNo=MP202612101530238346 expireSeconds=300
POST .../payments/{payNo}/sync       → advanced=false，日志「code=40004 交易不存在」（顾客未扫码，正常）
```

**三把密钥的配对关系已验证**（这是最容易搞错的地方）：

| 密钥 | 开头 | 长度 | 与私钥 |
|---|---|---|---|
| 应用私钥 | `MIIEvgIBADAN` | 1624 | — |
| 应用公钥 | `MIIBIjANBgkq` | 392 | **配对**（已上传支付宝，本地不用） |
| 支付宝公钥 | `MIIBIjANBgkq` | 392 | **不配对**（平台生成，用于验回调） |

应用公钥与支付宝公钥开头完全一样，肉眼无法区分。`scripts/alipay-finish.sh` 用
「私钥签名 + 传入公钥验签」判定：验得通就是贴成了应用公钥，直接拒绝写入。

### 手机付款（顾客用自己手机付，不装 App）

沙箱钱包只提供 Android 版，iPhone 上扫码后跳转 App 必然失败。为此做了一条
浏览器内付款通道，它现在是收银台的常规能力，不再只是 iOS 的补救手段。

```
GET  /pay/checkout/{payNo}            → 付款页（免登录），显示金额 + 「立即付款」
GET  /pay/checkout/{payNo}/done       → 付完款的结果页，主动查单后如实报告
GET  /pay/checkout/{payNo}/qr.png     → 该付款页的二维码 PNG，收银员直接给顾客扫
POST /admin/cashier/orders/{id}/pay-qr → data.payUrl（alipay.trade.wap.pay 的 GET 链接）
```

付款页把顾客留在 Safari 里，点「立即付款」→ 支付宝移动收银台 → 点「继续浏览器付款」→
出现「支付密码登录 / 手机号登录」，用买家账号的登录密码与支付密码即可付完，全程不装 App。
二维码与 `payUrl` 用同一个 `out_trade_no`，谁先付都算这一单（已实测同号 precreate 不冲突）。

**二维码由服务端出图**（`moxi-pay` 的 `support/QrCodePng`，zxing），前端一个
`<img src="/pay/checkout/{payNo}/qr.png">` 就能用，不需要前端二维码库。

**结果页不轻信回跳**：支付宝 `return_url` 只代表「用户在支付宝点完了」，钱到没到账要以
异步通知或查单为准。`/done` 会先 `syncFromAlipay` 再读状态，查到才显示「付款成功」，
否则显示「尚未到账」。查单本身失败也只降级成「尚未到账」，不能让顾客看到白屏。

**对外地址必须可配**：本地服务跑在 localhost，手机访问不到，二维码里如果编进 localhost
就等于废码。用 `moxi.pay.checkout.base-url`（环境变量 `MOXI_CHECKOUT_BASE_URL`）显式指定：

```bash
export MOXI_CHECKOUT_BASE_URL=http://10.83.64.20:8081   # 换成自己 Mac 的局域网 IP
```

留空则从当前请求的 Host 推导，适合生产前后端同域名。解析逻辑集中在
`CheckoutProperties.resolveBaseUrl`，付款页与二维码共用，避免两边算出不同地址。

`payUrl` 生成失败只记 warn、不抛异常——二维码是主路径，链接只是备用入口。

### 收银台页面（已接通）

`moxi-admin-api/src/main/resources/static/cashier.html`，单文件、无构建步骤，登录后直接用。
访问 `http://<门店局域网IP>:8081/cashier.html`，账号 `admin / admin123`。

- 目录分「项目 / 卡项 / 商品」三栏，数据来自 `/admin/catalog/*`；商品显示库存，无货置灰
- 会员按手机号或 ID 检索，选中后显示积分与储值余额
- 收款方式：支付宝（出二维码 + 轮询查单）、现金、刷卡、储值余额
- 支付宝走 `pay-qr` → 弹窗渲染 `/pay/checkout/{payNo}/qr.png` → 每 3 秒
  `POST /admin/cashier/payments/{payNo}/sync`；也可点「我查一下」手动触发
- 余额支付先 `POST /member-cards/{id}/consume?amount&bizNo=订单号` 再 confirm-offline

**两个必须知道的实现细节**（都是踩过的坑）：

1. **19 位雪花 ID 必须转成字符串再解析**。订单 ID 超出 `Number.MAX_SAFE_INTEGER`，
   `JSON.parse` 会静默改值，回传后端报「订单不存在，id=…9000」（真实 id 尾号 …9994）。
   页面里用正则把 16 位以上整数包成字符串：
   `text.replace(/([:\[,]\s*)(-?\d{16,})(?=\s*[,}\]])/g, '$1"$2"')`
2. **判断是否付款要看订单状态，不能只看支付单**。支付单 `status=1` 但订单仍
   `status=0` 时，说明回调里订单侧没推进成功；`syncFromAlipay` 现在会对这种
   情况补一次 `markPaid`（幂等），页面则据 `res.order.status===1` 才显示收款完成，
   否则红字提示「已到账但订单未推进，请到后台核对」。

### 排班页面（已接通）

`moxi-admin-api/src/main/resources/static/schedule.html`，与收银台同一套视觉语言，
顶栏可互相跳转。访问 `http://<门店局域网IP>:8081/schedule.html`。

- 周视图：行是技师、列是周一到周日，一格一天。每行左侧显示该技师本周总时长
- 有班次：绿底显示 `09:00–18:00` 与备注；当天有未完成预约时转金色并标「N 个预约」
- 休息：空格子点一下即弹「新增班次」，日期和技师已预填
- 点已有班次可改时间/备注或删除。**班次上还有未完成预约时后端会拒绝删除**，
  提示「该班次还有 N 个未完成预约，请先改约或取消」——这是有意为之，
  否则那些预约会变成「休息日也有客人」
- 批量排班：选技师 → 日期区间 + 重复星期 + 起止时间，一次生成整段班次

**修掉的两个缺陷**：

1. **`GET /admin/schedules/therapists` 把 `passwordHash` 发给浏览器**。
   原来直接返回 `SysUser` 实体，技师的口令哈希（`{noop}admin123`）明文可见。
   现在收窄为 `TherapistView(id, name)` 记录类，并有测试锁住这个行为。
2. **批量排班撞上任何一天已有班次就整批回滚**。原跳过判断用 `countSameStart`
   （同起始时间），若某天已有 `10:00-20:00`、再按 `11:00-19:00` 批量排，
   同起始判断放行 → 进入 `build()` 的重叠校验抛异常 → 事务回滚，
   用户看到「该技师此时段已有班次」而前面明明有空天。改用 `countOverlap`，
   重叠的那天跳过、其余照排。实测 12-14 至 12-27 有 5 天冲突时正确生成 5 个新班次。

另把 `SecurityConfig` 的静态页白名单从 `/cashier.html` 改成 `/*.html`，
否则每加一个页面都要改配置、否则静默 403。

### 预约看板页面（已接通）

`moxi-admin-api/src/main/resources/static/appointments.html`，与收银台、排班同一套视觉语言，
顶栏三页互相跳转。访问 `http://<门店局域网IP>:8081/appointments.html`。

- 按天查看：‹ › 翻日，「回到今天」一键归位，标题显示星期与日期
- 每单一行：时间与时长、项目、会员手机号、技师、单号、来源（小程序/门店/电话）
- 状态色条：待确认琥珀、已确认蓝、已到店绿、已完成/已取消/爽约灰
- 顶部状态筛选带实时计数，右侧汇总「待接待 N / 共 M 单」
- 操作按钮按状态给，不按状态裁剪的话点了必然报「状态已变更」：
  - 待确认 → 确认 / 取消
  - 已确认 → 到店 / 爽约 / 取消
  - 已到店 → 核销 / 取消
  - 已完成 / 已取消 / 爽约 → 无操作
- 代客预约：搜手机号或会员 ID 选人 → 选项目 → 选时段 → 提交
- 核销弹窗：选次卡（只列次卡且余次 > 0）+ 扣次数量，直接调 `/admin/checkout`

新增接口 `GET /admin/appointments?storeId=&date=`，返回 `AppointmentView`。
会员手机号一次批量查出，不是逐条查——一天几十单逐条查就是几十次往返。

**修掉的三个缺陷**：

1. **雪花 ID 在 JS 里丢精度**。`2130907849098993666` 经 `Number()` 变成
   `...664`，核销时报「会员卡不存在」。虽然解析响应时已用正则把大整数转成字符串，
   但提交时又 `Number()` 转回数字，等于把修好的改坏了。现在 id 一律以字符串提交
   （后端按 `Long` 接收字符串没有问题）。
2. **同一时刻有多位技师时，时段下拉会串人**。未指定技师时列表里
   李技师 `16:00` 和王技师 `16:00` 同时存在，`option.value` 都写 `16:00`，
   `select.value` 只能取到第一条，技师却按另一条回填，用户看到的和提交的对不上。
   改成 `value = "16:00|3"`（时间 + 技师 id），选时段时同步技师下拉。
3. **技师名留空导致看板显示「未指派」**。名字原由调用方传入，
   小程序和部分管理端不传就落成 `NULL`，库里 `therapist_id=2` 却
   `therapist_name IS NULL`，看板显示「技师 未指派」与实际指派矛盾。
   现在 `AppointmentServiceImpl` 在调用方没给名字时回查 `sys_user.realName` 补上；
   调用方给了就尊重（可能是门店手填的临时称呼）。

另：原「去核销」是个死链接——收银台只负责收款、从不调 `/admin/checkout`，
真正扣次数关预约的接口一直没有 UI。改为看板内直接核销。

### 经营报表页面（已接通）

`moxi-admin-api/src/main/resources/static/report.html`，顶栏五页互通。
访问 `http://<门店局域网IP>:8081/report.html`。

- 预设区间：今天 / 近 7 天 / 近 30 天 / 本月 / 上月，右侧显示「起 — 止 · 共 N 天」
- 四个指标卡：净收入（主）、订单数（含客单价）、开卡（含金额）、退款
- 支付方式横条：现金 / 微信 / 支付宝 / 会员余额 / 收款码 / 卡项，各带金额与占比
- 每日净收入柱状图：逐日一柱，右上角「日均 ¥x · 最高 ¥y」
- 项目销量表：核销笔数、服务次数、会员数、金额、占比
- 库存周转表：期初 / 入库 / 出库 / 期末、日均出库、周转天数
- 环比：区间跨度 > 1 天时，并行再查一份等长的上一区间做对比

四个接口一次 `Promise.all` 并行取回，不是串行等待。

### 提成页面（已接通）

`moxi-admin-api/src/main/resources/static/commission.html`。四个分栏：

| 分栏 | 内容 |
|---|---|
| 业绩 | 按员工聚合：业务笔数、业绩额、提成率、应计提成、已结算、待结算 |
| 明细 | 逐条提成记录：时间、员工、计提对象、基数、比例、提成、状态 |
| 结算单 | 结算单号、员工、区间、记录数、金额、状态，可撤销 |
| 规则 | 规则名、业务类型、角色、提成、优先级、启停，可增改停 |

- 预设区间：近 7 天 / 本月 / 上月 / 本年
- 业绩行里「待结算 > 0」才有「结算」按钮，点了弹出结算弹窗
- 结算弹窗的员工下拉复用业绩列表里的人（选项写「姓名 · 待结 ¥x」），
  不为选人再引一个员工接口
- 规则弹窗：计算方式切 RATE / FIXED 时，比例与固定金额两个输入框互换

**比例的单位换算**：后端 `rate` 是小数（`0.15`），界面按百分数输入与展示，
提交时 `rate: ratePct / 100`，展示时 `rate * 100`。两边都不改，改的是边界那一层。

**明细里 FIXED 类型只显示「固定」**：记录里只存了 `rate`，没有单价字段，
拿 `fixedAmount` 硬凑会显示成 `¥0.00/件`，不如老实写「固定」。

### 会员档案页面（已接通）

`moxi-admin-api/src/main/resources/static/members.html`。三个指标卡（会员总数 / 账户余额合计 /
积分合计）、搜索框（手机号或会员 ID，260ms 防抖）、会员名单表，点行从右侧抽屉展开
档案 + 持卡 + 最近流水，三路 `Promise.all` 并行。

列表主列是**手机号**，会员号只显示后 6 位（`#…28214657`），完整值挂在 `title` 上。
19 位雪花 ID 铺满一列会把表格撑散，而收银员认人靠的是手机号。

**「未绑手机」是常态而不是异常**：`openid` 直接注册的会员没有手机号，页面照常列出，
不隐藏——恰恰是这些档案需要被补全。

### 项目与卡项页面（已接通）

`moxi-admin-api/src/main/resources/static/catalog.html`。双 tab：

| tab | 内容 |
|---|---|
| 服务项目 | 项目 / 分类 / 单价 / 时长 / 耗材数 / 是否计提成积分 / 状态 |
| 卡项 | 卡项 / 类型 / 售价 / 面值或次数 / 有效期 / 可用项目数 / 状态 |

项目行点开抽屉可改单价与时长、维护耗材清单、上下架。耗材清单**整单提交**：

```
POST /admin/catalog-admin/projects/{id}/materials
[{"skuId":3,"quantity":2}]
```

而不是 `POST .../materials` 加一条、`DELETE .../materials/{skuId}` 删一条。理由是耗材清单是
「一次服务消耗什么」的完整描述，逐条增删会让调用方和数据库各持一半状态，对不上账时
无从判断谁对。前端也照此实现：本地 `draft` 数组就是全量，改一次提交一次。

### 库存页面（已接通）

`moxi-admin-api/src/main/resources/static/inventory.html`。双 tab：

- **库存总览**：三个指标卡（库存金额按成本价 / 商品种类 / 低于预警线数）+ 商品表
  （现有 / 锁定 / 可用 / 预警线 / 成本金额 / 状态）。低于预警线的行左侧一条朱红色条，
  并排到最前面。
- **出入库流水**：采购入库 / 销售出库 / 核销消耗 / 盘点 / 退货入库五类分段筛选，
  正数绿、负数红。

盘点在抽屉里做：填「盘点后数量」+ 备注，提交后按差额生成一条 `STOCKTAKE` 流水。

**盘点为什么填目标值而不是增减量**：仓管数完货只知道「现在有多少」，
让他自己算差额是多余的出错机会。后端 `adjust` 拿目标值减账面值，正数走 `increase`、
负数走 `deduct`，库存不够扣时抛「库存不足」——这种情况说明账面数据已经错了，
需要人工核对而不是硬改。

**总览以 sku 表为基准 left join 库存表**，不是反过来：反过来的话从没入过库的商品会
整个消失，恰恰是这种商品最需要被看见。

### 公共样式与脚本

`static/app.css` 与 `static/app.js`。会员、项目、库存三页要复用同一批组件
（登录门、顶栏、toolbar、表格、tag、抽屉、toast、格式化函数），再复制三遍就会各改各的。

`SecurityConfig` 放行这两个文件：

```java
.requestMatchers(HttpMethod.GET, "/app.css", "/app.js").permitAll()
```

`app.js` 里有一处不得不做的处理——19 位雪花 ID 超出 JS 安全整数范围，
`JSON.parse` 会静默改值：

```js
const BIG_INT = /([:\[,]\s*)(-?\d{16,})(?=\s*[,}\]])/g;
body = JSON.parse(text.replace(BIG_INT, '$1"$2"'));
```

### 三个新 controller 与它们的测试

| 类 | 路径 | 与既有类的分工 |
|---|---|---|
| `MemberArchiveController` | `/admin/member-archive` | `MemberController` 只管「找人」，要轻要快（收银台开单前）；这个给管理页面一次取齐 |
| `CatalogAdminController` | `/admin/catalog-admin` | `CatalogController` 只返回在售项；这个含下架、能改状态、能维护耗材 |
| `InventoryController` | `/admin/inventory` | 库存变动由订单与核销驱动，这里只负责「看得见」与「手工纠正」 |

测试共 51 个用例（`CatalogAdminControllerTest` 20、`InventoryControllerTest` 18、
`MemberArchiveControllerTest` 13），覆盖的都是会静默出错的地方：

- 从没入过库的商品仍出现在总览里、可用量减掉锁定量、成本金额用成本价不是售价、
  预警线是 `<=` 且 `0` 表示不设预警、缺货排前面
- 盘点数量没变不写流水、盘盈走 `increase`、盘亏传差额绝对值、校验先于删除
  （否则清单被清空却插不回去）
- 会员详情只把状态 1 算作生效卡、无卡时不除零、等级表为空时回落「普通会员」

**纯单测里的一个坑**：`LambdaQueryWrapper` 解析字段名依赖 MyBatis-Plus 的表信息缓存，
不启动容器时 `getSqlSegment()` 会抛 `can not find lambda cache for this entity`。
两个测试类各加了一个 `@BeforeAll` 手工灌缓存：

```java
TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Sku.class);
```

`verify(mapper).updateById(any())` 也不行——`BaseMapper` 同时有 `updateById(T)` 和
`updateById(Collection<T>)` 两个重载，`any()` 匹配不出是哪个，要写 `any(Project.class)`。

### 页面导航

顶栏统一为十一个页面：收银台 · 预约 · 排班 · 会员 · 充值 · 项目 · 库存 · 报表 ·
提成 │ 充值规则 · 门店资料。前九项是日常业务，后两项带 `class="sys"` 与业务页在
视觉上分开。当前页带 `aria-current="page"`。新增页面已被 `SecurityConfig` 里的
`/*.html` 通配覆盖，不必再改安全配置。

顺序按「一天的动线」排：开门先看预约，再看排班，客人来了查会员、开单选项目、
消耗扣库存，日终看报表与提成。

### 本轮修掉的三个缺陷

1. **会员搜索输入 19 个数字就 500**。`MemberController` 原写法
   `kw.matches("\\d{1,19}")` 放行后直接 `Long.parseLong(kw)`，
   19 个 9 超出 `Long.MAX_VALUE` 抛 `NumberFormatException`。
   收银员敲错一位就从「查无此人」变成「系统错误」。抽出 `parseId`，
   解析失败返回 `null`，整串按手机号模糊匹配。
2. **报表区间上限差一天**。`ChronoUnit.DAYS.between(start, end) > 366` 中
   `between` 比「含首尾的天数」少 1，于是 `2025-12-09 ~ 2026-12-10`
   （含 367 天）能过校验，与提示「不能超过 366 天」不符。改为 `>= 366`。
3. **路径写错被说成「系统错误」**。`GET /admin/schedule/therapists`
   （少个 s，正确是 `/admin/schedules/therapists`）原本回
   `{"code":500,"message":"系统错误"}`，日志里才看得到
   `NoResourceFoundException`。`GlobalExceptionHandler` 补两个处理器：
   `NoResourceFoundException` / `NoHandlerFoundException` → 404「资源不存在」；
   `HttpRequestMethodNotSupportedException` → 400 并带上实际方法名。

另：`/favicon.ico` 原本每次页面加载都回 403，日志里刷一条。补了
`favicon.svg`（朱红底 + 白「艾」字），并在安全配置里放行图标类静态文件。

### 待联调

扫码付款这一步需要人工用沙箱买家账号扫二维码，本地无法自动化。扫完后：
- 有公网回调 → `/pay/notify/alipay` 自动推进
- 无公网 → 打开 `/pay/checkout/{payNo}/done` 会自动查单，或调
  `POST /admin/cashier/payments/{payNo}/sync`

沙箱买家账号在开放平台「沙箱账号」页查看（含账号、登录密码、支付密码）。

## 五期：充值中心（充值规则 + 充值记录）

充值此前只能通过 `MemberCardController` 的通用充值接口直接加余额，没有「充多少送多少」
的活动概念，也没有一张可查的充值单。本期补齐这两块，并把它拆成**规则维护**与**充值记录**
两个页面：规则是低频配置，记录是高频操作，混在一起会让收银员误改活动。

### 数据表（新增 2 张，五期后共 32 张）

`db/schema.sql:556` 起新增两张表。

`acc_recharge_rule`（充值规则）：`threshold_amount` 命中门槛、`gift_amount` 赠送金额、
`scope` 适用范围文案、`status` 1 启用 / 0 停用。
`uk_acc_recharge_rule_amount (store_id, threshold_amount)` 保证同店同门槛唯一。

`acc_recharge`（充值单）：`recharge_no`（`MR` + `yyyyMMddHHmmss` + 4 位随机，风格同订单号）、
`member_card_id`（入账的储值卡，确认后才回填）、`amount` / `gift_amount` / `paid_amount`、
`pay_method`（扫码 / 手动 / 现金）、`status` 1 已完成 / 2 待确认 / 3 已作废、`rule_id`（命中的规则）。
三个索引：`(member_id, create_time)`、`(member_phone)`、`(status, create_time)`。

`db/schema.sql:628` 播种三档规则（1000→150 / 2000→400 / 5000→1200），`INSERT IGNORE` 可重复执行。

### 赠送金额怎么算

`RechargeRuleServiceImpl.matchByAmount` 做**精确等额匹配**：`threshold_amount = amount`，
不按比例、不向下取最近档、不兜底。充 1000 送 150，充 1200 就一分不送——
否则「充 5000 送 1200」会在充 4999 时也命中，等于给了个未定义的折扣。
门店想要连续档位就多配几条规则，而不是让代码去猜。

同店同门槛重复时 `create`/`update` 都拦下，报「已有充值 1000 元的规则，请直接修改那条」——
两条规则同时命中时送多少说不清。

### 入账口径

- **已完成**：`create` 时当场入账，`deposit()` 拆成**两条** `acc_transaction`：
  `储值充值 MR…`（`amount`）与 `充值赠送 MR…`（`gift_amount`）。
  分开记是为了对账时能区分「收进来的钱」与「送出去的钱」，`DEPOSIT` 业务类型不变。
- **待确认**：只落 `acc_recharge` 一行，不动卡余额；`POST /recharges/{id}/confirm` 才入账。
  适合「顾客说转了但还没到账」的场景。
- **作废**：已完成单要先把钱扣回来（`consumeBalance` 冲回 `amount + gift_amount`），
  余额不足（已被消费）时直接拒绝并报「卡内余额 X 元不足冲回 Y 元（已被消费）」——
  宁可让店员先处理消费记录，也不留一张白送余额的作废单。作废原因追加到 `remark` 尾部。
- 充值只能进储值卡：`requireStoredCard` 过滤 `CardType.STORED`，次卡没有余额概念，
  会员没开储值卡时报「请先在会员页开通储值卡后再充值」。

### 接口清单

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/admin/recharge-rules?status=` | 规则列表，按门槛升序 |
| GET | `/admin/recharge-rules/stats` | 规则总数 / 启用数 / 最高赠送档 |
| GET | `/admin/recharge-rules/match?amount=` | 试算某金额命中哪条规则，前端填金额时实时提示 |
| POST | `/admin/recharge-rules` | 新建规则 |
| PUT | `/admin/recharge-rules/{id}` | 修改规则 |
| PUT | `/admin/recharge-rules/{id}/status?status=` | 启停，只认 0 / 1 |
| DELETE | `/admin/recharge-rules/{id}` | 删除规则（历史充值单靠 `rule_id` 快照，不受影响） |
| GET | `/admin/recharges/stats?month=` | 本月充值总额 / 笔数（扫码 · 手动）/ 赠送金额 / 未消耗余额 |
| GET | `/admin/recharges?phone=&payMethod=&status=&from=&to=` | 充值记录列表 |
| GET | `/admin/recharges/{id}` | 单条详情 |
| POST | `/admin/recharges` | 新建充值单（`status` 缺省 1 已完成，传 2 则待确认） |
| POST | `/admin/recharges/{id}/confirm` | 待确认 → 已完成并入账 |
| POST | `/admin/recharges/{id}/void` | 作废，已完成单会冲回余额 |

`status` 查询参数中文数字都认（`已完成`/`待确认`/`已作废` 或 `1`/`2`/`3`），
因为前端筛选框给的是中文，直接透传比让页面做映射更不容易错。
`from`/`to` 是 `yyyy-MM-dd`，`to` 按自然日闭区间处理（`lt(to.plusDays(1).atStartOfDay())`），
选 12-11 能查到当天 23:59 的单。

### 页面

`static/recharge-rules.html`：三个 KPI 卡（规则总数 / 启用中 / 最高赠送档）+ 全部·启用中·已停用
分段 + 规则卡列表（「充 1,000 送 150」大字 + 启用开关 + 编辑/删除）。
`static/recharge.html`：四个 KPI 卡（本月充值总额 / 笔数 / 赠送金额 / 未消耗余额）+
筛选条（手机号 / 付款方式 / 状态 / 日期区间）+ 充值记录卡片列表。
待确认的单才有「确认到账」按钮，已完成的只有「作废」。

两个页面都从导航第 5 项「充值」进入，规则页单独挂在导航末尾的「充值规则」，
`class="sys"` 与业务页在视觉上区分开。

### 一个显示上的坑

金额原本一律走 `plainMoney`（两位小数），规则卡上「充 1,000.00 送 150.00」太吵。
`app.js` 补了 `amt(v)`：整元不带小数（`toLocaleString('zh-CN')`），非整元回落两位小数。
只用在**规则与概览**这类整数场景，收银台与流水仍用 `plainMoney`——那里差一分都是账。

## 六期：门店静态收款码图片

柜台那张「贴在桌上不动」的收款码，顾客扫它付钱进门店自己的账户。
它和收银台的「支付宝」是两件事：支付宝有回调、有有效期、订单级；这张图什么都没有，
全靠收银员看着顾客扫完、确认到账，再在收银台点「收款」并选「门店码」（`payType=QRCODE`）。

### 数据与存储

`sys_store` 加一列 `pay_qr_path VARCHAR(255) NULL`（`db/migration_v6_store_qr.sql`，
全新环境直接跑 `schema.sql`）。只存**相对路径**（相对 `moxi.upload.dir`），
换域名换机器都不用改库。

`moxi.upload.dir`（环境变量 `MOXI_UPLOAD_DIR`）默认 `data/uploads`，图片落在
`data/uploads/store-qr/pay-qr-{storeId}-{timestamp}.{ext}`。文件名自己生成，
原始文件名带中文、空格、`../` 一律不用。`data/uploads/` 已进 `.gitignore`——
这是运行时数据，备份时和数据库一起搬。

上传上限 4MB（`spring.servlet.multipart.max-file-size`），只收 PNG/JPG/WEBP。
**不接 SVG**：SVG 能带脚本，等于给自己开个 XSS 口子。

### 接口清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/admin/stores/{id}` | 门店信息，含 `hasPayQr` 与 `payQrVersion` |
| POST | `/admin/stores/{id}/pay-qr` | 上传/替换收款码，`multipart` 字段名 `file` |
| DELETE | `/admin/stores/{id}/pay-qr` | 删除收款码，收银台按钮随之隐藏 |
| GET | `/admin/stores/{id}/pay-qr/image` | 图片本体，未配置返回 404 |

替换时旧图会被删掉：同一家店只会贴一张码，留着旧文件只会在备份里堆垃圾。
门店不存在返回 `404 门店不存在`，不返回 200 空壳——空壳会让页面误以为「没配图」。

`payQrVersion` 就是库里的相对路径，前端拼在图片 URL 后面（`?v=`），
换图后文件名变了，浏览器不会拿旧缓存。

### 图片为什么不走静态资源

`/admin/stores/*/pay-qr/image` 在 `SecurityConfig` 里放行（`permitAll`），
和 `/pay/checkout/**` 同级。原因：收银台要带 JWT 取图，但顾客手机上的页面也可能要展示。
图片本身不含顾客数据，放行不会泄露什么；反过来，把它做成静态资源挂在公开路径上，
等于把「扫码付给这家店」的入口送给任何拿到链接的人。

`Content-Type` 跟着实际文件走（`image/png` / `image/jpeg` / `image/webp`）。
写死 `image/png` 会让浏览器按错的格式解码，Safari 直接破图——
这是本轮修掉的一个真实缺陷，测试 `imageKeepsJpegType` 守着它。

### 页面

`static/store.html`（导航第 11 项「门店资料」，`class="sys"`）：
单面板「门店收款码」，左侧 220×220 预览、右侧说明 + 上传/删除。
图片用 `fetch` 带 JWT 取 blob 再挂 `<img>`，`load` 后 `revokeObjectURL`。

上传走的是**手写的 `fetch`**，不是 `app.js` 的 `api()`——后者固定发
`Content-Type: application/json`，multipart 用不了。

收银台（`cashier.html`）在付款方式选「门店码」且确实配了图时，才显示
「显示门店收款码给顾客扫」按钮；没配图就不显示，避免点开一个空框像系统坏了。
弹窗只展示图，不轮询、不查单——这张码本来就没有回调可查。

### 一个踩过的坑

`store.html` 的内联脚本里又写了一次 `const STORE_ID = 1;`，
而 `app.js` 顶层已经声明了同名常量。两个普通脚本共用一个全局作用域，
重复 `const` 会让**整段内联脚本** `SyntaxError` 直接不执行：登录表单没绑
`submit` 处理，点「登录」变成浏览器原生 GET 提交，URL 变成
`store.html?username=admin`。现象看着像后端登录坏了，其实一行 JS 都没跑。

排查手法：`typeof renderPreview` 返回 `undefined`（而 `typeof bootPage` 是
`function`，因为它在 app.js 里），就能定位到内联脚本没执行。
教训：`app.js` 已经声明的常量，页面里不要再声明一次。

### 第二个坑：图片「上传成功但读不出来」

`moxi.upload.dir` 是相对路径（默认 `data/uploads`），按**进程工作目录**解析。
`spring-boot:run` 默认把 cwd 设成模块目录 `moxi-admin-api/`，于是在仓库根上传的图
（`data/uploads/store-qr/...`）读不到，页面显示「图片读取失败」、接口返回 404，
而库里 `pay_qr_path` 明明有值。

修法：`moxi-admin-api/pom.xml` 给 `spring-boot-maven-plugin` 钉住
`<workingDirectory>${maven.multiModuleProjectDirectory}</workingDirectory>`，
不管从哪个模块启动，cwd 都是仓库根，路径解析结果一致。

### 第三个坑：同一毫秒连传两次，新图被自己删掉

文件名是 `pay-qr-{storeId}-{System.currentTimeMillis()}.{ext}`。收银台连点两下
「上传」，两次调用落在同一毫秒，生成的文件名一模一样；第二次写完图后，
`deleteQuietly(old)` 里的 `old` 正好就是刚写进去的这个文件名，于是新图被删了，
库里 `pay_qr_path` 有值、文件却不存在，页面报「图片读取失败」。

这个缺陷是被 `SysStoreServiceTest.onlyOneFileLeftAfterRepeatedUploads` 抓出来的——
它原本偶发失败（取决于两次调用是否同毫秒），单跑十次才炸一次，很容易被当成
环境问题忽略。修法是删旧文件前先比一下路径：`old` 与新的相对路径相同就跳过删除。

## 七期：会员等级与积分

会员此前只有「积分」一个数字（`mbr_member.points`），没有等级，也没有任何一笔
积分是怎么来的记录：收银时送不送分、送多少，全靠人工拍脑袋。本期把等级与积分
做成两条独立规则，并在收款/退款时自动执行。

### 数据表（复用 2 张，无新增）

七期后仍是 32 张表——`mbr_level` 与 `mbr_points_log` 一期就建好了，一直空着。

`mbr_level`：`level_no`（档位序号，同店唯一）、`upgrade_amount`（累计消费门槛）、
`discount_rate`（折扣率，1.00 为不打折）、`points_rate`（积分倍率）、`status`。
`db/schema.sql:634` 播种四档：普通 0 元 1.00 倍 / 银卡 1000 元 0.95 折 1.2 倍 /
金卡 3000 元 0.90 折 1.5 倍 / 黑卡 8000 元 0.85 折 2.0 倍。

`mbr_points_log`：`change_points`（正负）、`before_points` / `after_points`（变动前后快照）、
`biz_type`、`biz_no`（关联订单号）、`remark`。记 before/after 是为了对账时能一眼看出
「这 100 分是从 1280 扣到 1180」，而不是只有个孤零零的 `-100`。

### 四条口径

- **等级只升不降**：按 `SUM(paid_amount - refund_amount)` 算累计消费，
  退款后即使跌破门槛也不降档。降档会让老顾客觉得「越退越亏」，而且门店没有
  任何手段补偿；真要清理等级，用页面上的「停用」按钮，那是明确动作。
- **折扣只作用整单**：`discountFor` 返回 `total × (1 - rate)`，`HALF_UP` 到分，
  上限不超过整单金额。不做单品级折扣——同一单里项目与卡项的折扣叠加规则
  说不清，门店也解释不了给顾客听。
- **积分向下取整**：`pointsFor` 用 `RoundingMode.DOWN`。128.99 元 × 1.2 倍 = 154.788，
  送 154 不送 155。多送的那一分是门店白给，日积月累对不上账。
- **部分退款不动积分**：只有全额退款才 `revokeByBizNo` 收回该单积分。部分退款
  按比例扣分会让「退了 10 元结果扣了 100 分」这种账算不明白，宁可不动。
  收回时若会员已把积分花掉，只扣到 0 为止（`Math.min(want, before)`），不打成负数。

### 收款与退款怎么接入

`OrderServiceImpl.markPaid` 在开卡、计提成之后调 `grantPoints(orderId)`：
先 `pointsService.gainOnConsume(...)` 写一条 `CONSUME_GAIN` 流水，
再 `memberLevelService.upgradeIfHigher(memberId, sumPaidByMember(memberId))` 升档。
整段包在 try/catch 里只 `log.warn`——**积分失败不能让已收的钱回滚**，
钱是真的进来了，积分是附加权益，两者不能绑死。

`refund` 在全额退款分支里、作废提成之后调 `pointsService.revokeByBizNo(memberId, orderNo, remark)`，
写一条 `CONSUME_GAIN_REVOKE`。幂等靠查 `biz_no + biz_type` 是否已有撤销记录，
重复调用返回 0 不再扣。

### 接口清单

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/admin/member-levels?status=` | 等级列表，按档位升序 |
| GET | `/admin/member-levels/stats` | 档位总数 / 启用数 / 最高折扣档 |
| GET | `/admin/member-levels/match?amount=` | 试算某累计消费落在哪一档 |
| GET | `/admin/member-levels/of/{memberId}` | 某会员当前等级与折扣/倍率 |
| POST | `/admin/member-levels` | 新建档位 |
| PUT | `/admin/member-levels/{id}` | 修改档位 |
| PUT | `/admin/member-levels/{id}/status?status=` | 启停，只认 0 / 1 |
| DELETE | `/admin/member-levels/{id}` | 删除档位（有会员挂着时拒绝） |
| GET | `/admin/points/stats` | 会员总数 / 积分总量 / 本月送出 |
| GET | `/admin/points/{memberId}` | 某会员当前积分 |
| GET | `/admin/points/{memberId}/logs?limit=` | 积分流水，默认 50 条 |
| POST | `/admin/points/{memberId}/adjust` | 人工加减分，`remark` 必填理由 |

删除档位前会 `countByLevel` 查有没有会员挂着，有就报「还有 N 位会员在这一档」。
档位不是配置项，删掉会让挂着它的会员失去等级，所以宁可不给删。

人工调整必须写原因：`remark` 为空直接 `PARAM_ERROR`。积分是真金白银换来的权益，
「谁在什么时候因为什么给人加了 100 分」是事后唯一能查的东西。

### 页面

`static/member-levels.html`：三个 KPI 卡（档位总数 / 启用中 / 最高折扣）+ 全部·启用中·已停用
分段 + 档位卡列表（「满 3,000 元」大字 + 「整单 9 折 · 1.5 倍积分」+ 启用开关）。
骨架照抄 `recharge-rules.html`，折扣文案由 `discountText(rate)` 统一转换
（0.88 → 「8.8 折」，1 → 「不打折」），避免各页面自己拼字符串拼出「0.88折」。

`members.html` 由表格改卡片：`.card.member-card` 左侧头像取手机号后两位，
右上角等级标签，卡身三列（积分 / 账户余额 / 建档），卡脚显示折扣提示 + 详情按钮。
会员抽屉在「最近流水」后新增「积分记录」区块，展示类型 / 变动 / 结余三列。

十二个页面的导航在「充值规则」之后插入「会员等级」，`class="sys"` 与充值规则同组——
等级和充值规则都是低频配置，和日常业务页在视觉上要分开。

### 本轮修掉的三个缺陷

1. `PointsServiceTest.revokeTakesBackConsumedPoints` 误 `verify(pointsLogMapper.insert)`，
   实际实现走的是 MyBatis-Plus 的 `this.save(...)`，mock 不到 mapper。改为
   `verify(service).save(argThat(...))`。
2. `MemberLevelServiceTest.createRejectsDiscountOutOfRange` 多了一个
   `doReturn(0L).when(service).count(any())`，该分支在校验折扣时就抛了，走不到重名检查，
   Mockito 报 `UnnecessaryStubbing`。删掉这条 stub。
3. `MemberControllerTest.mapsOnlySafeFields` 加了 `assertNotNull(createTime)`，
   但测试构造的 `Member` 没 set 这个字段。字段本身该返回（卡片要显示建档日期），
   断言不该加——删断言，保留 `row.put("createTime", ...)`。

## 八期：订单列表与订单页

收银台只会「开单收款」，事后想翻一笔单只能靠单号猜。这一期补上订单查询：
一个列表接口、一个详情接口、一个概览接口，加一个 `orders.html`。

### 接口清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/admin/orders` | 列表，支持 `orderNo` 模糊、`phone` 精确、`status`、`orderType`、`from`/`to`、`limit` |
| GET | `/admin/orders/summary` | 今日成交笔数、今日实收、全店待支付笔数 |
| GET | `/admin/orders/{id}` | 详情，带明细行与会员手机号 |

### 两个设计取舍

1. **手机号走 join，不跨模块依赖。** `mbr_member` 的实体在 `moxi-member`，
   订单模块不依赖会员模块，所以 `OrderQueryMapper` 里直接
   `LEFT JOIN mbr_member m ON m.id = o.member_id AND m.deleted = 0` 取 `phone`，
   与 `MemberPointsMapper` 裸操作 `mbr_member` 是同一套做法。列表页要显示「谁买的」，
   只给 `memberId` 收银员认不出来。
2. **日期按自然日闭区间。** 前端传 `to=2026-12-11`，controller 里转成
   `to.plusDays(1).atStartOfDay()`，SQL 用 `<`。这样传同一天当起止也能查到当天全部单据，
   不会漏掉 23:59 那一单。
3. **`limit` 硬顶 200。** 列表一次拉太多会拖慢页面，`OrderServiceImpl.listViews` 里
   `Math.min(Math.max(limit,1),200)`，不传默认 50。

### 页面

`static/orders.html`：三个 KPI（今日成交 / 今日实收 / 待支付）+ 订单卡列表
（单号、客户手机号脱敏或「散客」、建单时间，卡身三列应收·实收·已退或优惠，
卡脚类型标签 + 状态标签 + 详情按钮）。点「详情」开右侧抽屉，上半是 `dl.kv` 字段表，
下半是明细表 `table.tbl`。

一个输入框同时认单号和手机号：`/^\d{6,}$/` 判定为手机号走 `phone`，其余走 `orderNo`。
收款方式在库里是英文枚举（`CASH`/`ALIPAY`/`QRCODE`…），页面用 `PAY_LABEL` 映射成中文，
界面上不出现英文。

十三个页面的导航在「收银台」之后插入「订单」，位置紧跟收银台——
开单和查单是同一件事的两头。

### 本轮修掉的一个缺陷

`OrderServiceTest` 的 `setUp()` 用 8 个参数构造 `OrderServiceImpl`，
新增 `OrderQueryMapper` 后编译失败。补一个 `@Mock OrderQueryMapper` 传进去即可。
另外给新代码补了 4 个测试：`limit` 顶到 200、不传默认 50、详情填明细与手机号、
`SUM` 无数据返回 `null` 时概览要显示 0 而不是 `NaN`。

## 九期：消息中心与消息页

`moxi-message` 早就有发送链路（`NoticeService.dispatchDue` + `NoticeSender`），
也有 `POST /admin/notices/generate` 扫明天的预约和七天内到期的次卡入队，
但门店没有任何地方能看见队列——提醒发出去了没有、失败了几条、失败原因是什么，
全靠翻数据库。这一期把队列摆到台面上。

### 接口清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/admin/notices` | 列表，支持 `phone`、`noticeType`、`channel`、`sendStatus`、`limit` |
| GET | `/admin/notices/stats` | 待发送 / 已发送 / 发送失败 / 今日新增，附待发按类型分布 |
| POST | `/admin/notices/{id}/requeue` | 失败的消息重新排队 |
| POST | `/admin/notices/generate` | 生成预约与次卡到期提醒（原有） |
| POST | `/admin/notices/dispatch` | 立即推送一批（原有） |

### 三个设计取舍

1. **`sendStatus` 传 `-1` 表示「未发出」。** 库里 0 是待发送、2 是发送失败，
   门店真正关心的是「这条还没发出去」这个合集，所以列表接口把 `-1` 翻译成
   `send_status IN (0,2)`，页面下拉里也就有「未发出」这一项。
2. **重新排队只动失败态。** `requeue` 的 SQL 带 `AND send_status = 2`，
   成功或待发的记录改不动。否则手一抖点两下，一条已经发出去的消息会再发一遍。
3. **手机号同样走 join。** 与订单列表一致，`LEFT JOIN mbr_member` 取 `phone`，
   消息模块不依赖会员模块。

### 页面

`static/notices.html`：四个 KPI（待发送 / 已发送 / 发送失败 / 今日新增，
待发送那张卡副标题直接列出按类型的积压分布）+ 消息卡列表
（会员手机号脱敏或「会员已删除」、标题、计划发送时间，卡身三列类型·通道·关联单号，
卡脚状态标签 + 失败时的「重新排队」+ 详情按钮）。抽屉上半是 `dl.kv` 字段表，
下半是消息全文（`.msg-title` + `.msg-body`，正文 `pre-wrap` 保留换行）。

工具栏三个按钮：「刷新」「生成提醒」「立即推送」。生成提醒会告诉你
新增了几条预约提醒、几条到期提醒，一条都没有时提示「没有需要提醒的预约或次卡」。

十四个页面的导航在「提成」之后插入「消息」。

### 一个坑

`NoticeController` 新加的 `trimToNull` 第一次用脚本插到了类中间，
编译报「找不到符号: 方法 trimToNull」，把私有方法挪到类尾才对。
`NoticeServiceTest` 也因为 `NoticeServiceImpl` 构造器多了一个
`NoticeQueryMapper` 而编译失败，补 `@Mock` 传进去即可。

### 验证

在库里把一条历史消息改成 `send_status=2` 并写一句失败原因，页面立刻显示红色
「发送失败」标签和「重新排队」；点重新排队后落库为 `send_status=0`、`fail_reason=NULL`，
KPI 从「发送失败 1」变成「待发送 1」；再点「立即推送」，该条 `send_status=1`
并写入 `send_time`。全仓 `mvn -o test` 333 个测试通过。

## 十期：首页概览

`/` 一直是 404：`SecurityConfig` 放行了根路径，但 `static/index.html` 根本不存在，
也没有对应的接口。门店每天开门第一件事是「今天有几单、几个人来、收了多少钱、
有没有该补的货」，这些数散在报表、预约、库存、消息四个模块里，逐个页面翻太慢。
这一期补上首页。

### 接口清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/admin/dashboard` | 一次返回当天 KPI、近七天趋势、今日预约、缺货清单、待发消息；`storeId` 默认 1，`date` 缺省今天 |

响应结构见 `moxi-admin-api/.../dto/DashboardView.java`：`date` / `today` / `trend` /
`appointments` / `lowStock` / `pendingNotices`。

### 四个设计取舍

1. **一个请求合成四个模块。** 首页如果开四个请求，四份数据到达顺序不定，
   页面会先空后跳；合成一个响应虽然让 controller 依赖了四个模块的 service，
   但换来的是一次渲染到位，门店开屏不会闪。
2. **趋势固定七天，缺的日子补零。** `reportService.dailySettlementRange` 只返回
   有结算记录的日子，`trend()` 从 `day.minusDays(6)` 逐日填，没数就是 0，
   保证柱状图永远是七根，不会因为中间断一天就错位。
3. **缺货只取前六条。** 首页是提示不是库存页，`lowStocks()` 只收
   `warnStock > 0 && 库存 <= 预警线` 的启用商品，按名称排序后截前六。
   库存行不存在按 0 算——刚建的商品还没入库，比「没数据就不提示」更符合直觉。
4. **到店人数把「已到店」和「已完成」都算上。** 顾客做完项目后状态会流转到
   已完成，如果只数 ARRIVED，晚上的到店数会倒退，看着像人没来。

### 页面

`static/index.html`：六张 KPI（实收 / 净收入 / 今日单量 / 今日预约 / 会员总数 /
待办提醒）+ 2×2 面板（近七天实收柱状图、今日预约时间轴、该补货了、待发消息）。
工具栏「看昨天 / 刷新 / 去收银」——看昨天会把标题、KPI 文案、空态一起改成「昨日」，
不只换数字。

十四张页面的导航在「收银台」之前插入「概览」。

### 两个坑

1. **`Map.of()` 的 `get(null)` 会抛 NPE。** `phoneMap()` 没有会员时返回 `Map.of()`，
   散客预约的 `memberId` 是 null，直接 `phones.get(null)` 直接 NPE，整页 500。
   改成先判 `memberId == null`。这个坑是单元测试先炸出来的。
2. **改 `static/` 下的文件只重启不生效。** 静态资源在 `mvn install` 时被打进 jar，
   改完 CSS 必须重新 `install` 再重启，`curl` 一下确认新规则在不在。

### 验证

`/admin/dashboard` 返回当天 `orderCount=3 payAmount=1456.00 refundAmount=1280.00
netAmount=176.00 appointmentCount=2 memberCount=6`，趋势七天里只有 12-10 与 12-11
有值。库里把「艾条」的 `warn_stock` 改成 120（现有 98）、把一条历史消息改成
`send_status=0`，首页立刻出现缺货一行与待发消息一行，KPI「待办提醒」变 1。
窄屏（430px）下导航单独折成一行横向滚动，KPI 两列、面板单列。
全仓 `mvn -o test` 345 个测试通过。

## 十一期：员工账号

排班页的技师下拉、提成的员工归属都读 `sys_user`，但 `sys_user` 一直只有库里的三行
种子数据，没有任何增删改接口和页面。排班页那句「请先在基础数据里添加技师账号」
指向一个并不存在的入口——新店开张要加一个技师，只能找开发改库。

这一期把员工账号补齐：新增、改资料、启停、重置密码、删除。

### 数据表（复用 2 张，无新增）

`sys_user` 与 `sys_role` 都是建库时就在的，只是代码里没用到 `sys_role`。
本轮给 `SysRole` 补了实体与 mapper，角色下拉直接读库，不再在前端写死四个选项——
以后加一个「店长助理」只需插一行 `sys_role`，页面自动出现。

### 密码怎么存

库里原有的三行是 `{noop}admin123`，新密码写进去是 `{bcrypt}$2a$...`。
两种前缀同时存在还能互相校验，靠的是 `PasswordEncoderFactories.createDelegatingPasswordEncoder()`：
它按 `{前缀}` 选编码器，读到 `{noop}` 就用明文比较，读到 `{bcrypt}` 就 bcrypt 比对。
所以老账号不用迁移，改过密码的账号自动升级成 bcrypt。

编码器在 `SysUserServiceImpl` 里自己 `new` 一个，不从 Spring 注入：`moxi-system`
同时被 `moxi-admin-api` 和小程序端引用，而小程序端没有 `PasswordEncoder` bean，
构造器注入会让那边启动直接失败。

### 接口清单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/admin/staff` | 列表；`keyword` 同时匹配账号与姓名，`roleCode` / `status` 可选筛选 |
| GET | `/admin/staff/stats` | 概览：总数 / 在岗 / 技师 / 停用 |
| GET | `/admin/staff/roles` | 角色字典，页面下拉用 |
| GET | `/admin/staff/{id}` | 单个员工 |
| POST | `/admin/staff` | 新增，body 收明文密码 |
| PUT | `/admin/staff/{id}` | 改资料，`password` 留空表示不改 |
| PUT | `/admin/staff/{id}/password` | 重置密码 |
| PUT | `/admin/staff/{id}/status?status=0\|1` | 启停 |
| DELETE | `/admin/staff/{id}` | 逻辑删除（`deleted=1`） |

### 五个设计取舍

1. **收窄视图，不返回 `SysUser`。** 直接返回实体会把 `passwordHash` 一起吐给浏览器，
   哪怕前端不用也是泄露。`StaffView` 只留 id / 账号 / 姓名 / 角色码 / 角色名 / 状态 /
   是否内置账号，`passwordHash` 在类型层面就不存在。排班页的 `TherapistView` 是同一思路。
2. **`admin` 不许停用、不许删除。** 停用自己就再也登不进来，这个坑不好自己爬出来；
   页面上这两颗按钮对 `admin` 直接 `disabled`，后端也拦一道，不只靠前端。
3. **改资料时密码留空＝不改。** 空串按「没填」处理。否则编辑姓名时手一滑，
   密码就被清成空串，员工第二天登录不上还查不出原因。
4. **停用后从技师下拉里消失。** `listTherapists` 本来就带 `status=1`，
   所以停用一个技师账号，排班页的技师下拉立刻少一个人——离职直接停用即可，
   不用改排班逻辑。
5. **删角色不删数据。** `deleteStaff` 只置 `deleted=1`，`sys_user` 没有 `@TableLogic`，
   所以查询处都显式带 `deleted=0`。账号删了，历史排班与提成记录仍然指着这个 id，
   报表不会因为删人而少算。

### 页面

`static/staff.html`（导航末尾 `class="sys"` 组，排在「会员等级」与「门店资料」之间）：
四张 KPI（员工总数 / 在岗 / 技师 / 已停用）+ 卡片列表。每张卡片一个头像（姓名首字）、
姓名与角色标签、账号、右侧启停开关、底部「重置密码 / 编辑 / 删除」。
`admin` 的卡片多一个「店长账号」标签，开关与删除按钮禁用。

工具栏：全部 / 在岗 / 已停用三档 + 账号姓名搜索（300ms 防抖）+ 刷新 + 新增员工。
抽屉里新增与编辑共用一套表单；「重置密码」是另一个抽屉，要求输两次。

十六张页面的导航都加了这一项。加完之后导航有 16 项，1280 宽会折成两行把
「当前用户」挤下去，所以 `app.css` 的 `.topnav` 改成 `flex-wrap:nowrap` +
横向滚动（窄屏媒体查询里本来就是这么处理的），并把每项左右内边距从 11px 收到 9px。

### 验证

新建 `cashier01` 用 `123456` 登录成功；重复建同名报「账号「cashier01」已被占用，请换一个」；
密码填 `123` 报「密码长度需在 6 到 32 位之间」；角色填 `NOPE` 报「角色不存在：NOPE」。
改名不动密码后旧密码仍能登录；重置成 `newpass9` 后旧密码 401、新密码 200。
停用后登录 401，且 `/admin/schedules/therapists` 立刻少这个人；重新启用又出现。
停用/删除 `admin` 均被拒。删除后列表不再出现，库里是 `deleted=1` 而非物理删除。
全仓 `mvn -o test` 140 个测试通过。

## 十二期：角色权限

十一期把员工账号补齐之后，`sys_user.role_code` 只是列表里一个标签：技师登录进去
照样能重置店长密码、能看全店报表、能改提成规则。这一期把它变成真正的权限。

### 三档角色

| 角色 | 能做什么 | 不能做什么 |
| --- | --- | --- |
| `THERAPIST` 技师 | 看预约、自己的班表、会员档案、项目说明、消息列表 | 收银退款、开卡充值、改价上下架、改排班、发消息、看报表提成 |
| `CASHIER` 收银员 | 收银、订单、会员、充值、核销、库存盘点、日报表、代客预约 | 员工账号、门店资料、提成明细、会员等级与充值规则、人工调积分 |
| `ADMIN` / `STORE_MANAGER` | 全部 | — |

配置在 `SecurityConfig` 里，两个常量 `MANAGERS`、`FRONT_DESK` 撑起全部规则。
**为什么硬编码而不做成数据驱动**：`sys_role_permission` 表还没有页面去维护，
读一张空表只会把所有人挡在门外。等权限维护页做出来再迁。

### 容易漏的几处

- **`/admin/commission/**` 只写一条。** 原先拆成 `/rules/**` 与 `/settlements/**` 两条，
  结果明细 `/records` 与业绩 `/performance` 落在最后那条 `anyRequest().authenticated()`，
  收银员能看到别人的提成。`requestMatchers` 是顺序敏感的，第一条命中即生效，
  所以整段一条 `MANAGERS` 最稳。
- **人工调积分归店长。** 积分能换东西，调积分等于凭空发权益，
  和充值一样是钱的事，不能给收银员。
- **开卡与余额扣减也算钱。** `POST /admin/member-cards/members/*/open`、
  `*/deposit`、`*/consume` 三条要显式列进 `FRONT_DESK`——它们不在 `/admin/cashier/**`
  下面，只写路径前缀会漏。
- **消息的写操作归前台。** 发出去就是给顾客发短信，代表门店说话。
  `POST /admin/notices`、`/generate`、`/dispatch`、`/*/requeue` 全部 `FRONT_DESK`，
  `GET` 保持登录即可（技师要知道自己明天有几单提醒）。
- **预约的「确认」「到店」留给技师。** 代客预约（`POST /admin/appointments`）、
  取消、爽约归前台；但顾客到店技师自己知道，让他能点「到店」比让他去找收银员更快。

### 页面侧

`static/role-guard.js`（约 120 行，16 个页面都在 `<head>` 里引入）：

| 接口 | 作用 |
| --- | --- |
| `MOXI_ROLE.role()` | 当前角色码，读 `sessionStorage['moxi.cashier.role']` |
| `MOXI_ROLE.pageAllowed(path)` | 该角色能否打开这个页面 |
| `MOXI_ROLE.canEdit()` | 非技师；控制按钮显隐 |
| `MOXI_ROLE.canSeeMoney()` | 非技师；控制金额块 |
| `MOXI_ROLE.applyNav()` | 按角色收起导航项 |
| `MOXI_ROLE.guardPage()` | 越权访问直接跳回 `/index.html` |

`applyNav()` 每次先**还原**所有导航项的 `hidden` 再收起：同一台收银机上换账号登录时，
上一位留下的 `hidden` 不会自己消失，不还原就会越用越少。

登录成功时把 `roleCode` 写进 `sessionStorage`；`bootPage()` 每次进页面还会再拉一次
`/admin/profile/me` 用服务端现值覆盖本地缓存——店长改了某人的角色，那人刷新就生效，
不用等 token 过期。这个接口在用户记录被删时返回 `roleCode: null` 而不是 500，
页面按默认角色显示菜单，不至于登录后首页直接白屏。

页面级只读化只做了三处需要区分的地方，其余页面靠导航收起即可：

- `schedule.html`：技师看不到「新增班次」「批量排班」，空格子不加点击（`cursor:default`），
  图例第三项从「可加排班」改成「休息」。
- `catalog.html`：项目详情抽屉对技师只展示单价与耗材项数，底部一句
  「价格与耗材由店长维护」，没有编辑与删除。
- `appointments.html`：技师只有「确认」「到店」，没有「代客预约 / 取消 / 爽约 / 核销」。
- `notices.html`：技师隐藏「生成提醒」「立即推送」，失败消息也没有「重新排队」。

### 验证

技师登录：`GET /admin/staff` 403、`GET /admin/report/daily` 403、
`GET /admin/commission/records` 403、`POST /admin/schedules` 403、
`POST /admin/points/1/adjust` 403、`POST /admin/notices` 403、
`POST /admin/appointments` 403、`POST /admin/appointments/1/cancel` 403；
`GET /admin/appointments`、`GET /admin/points/1`、`POST /admin/appointments/1/arrive` 200。
收银员：`GET /admin/staff` 403、`GET /admin/commission/records` 403、
`POST /admin/points/1/adjust` 403，`GET /admin/report/daily` 200、
`POST /admin/appointments` 200（业务校验报「会员不能为空」）。
未登录 `GET /admin/staff` 401。

浏览器实测：技师导航只剩「概览 预约 排班 会员 项目 消息」六项；
直接敲 `/staff.html`、`/report.html`、`/commission.html`、`/cashier.html` 均被弹回 `/index.html`；
收银员十项、含报表不含提成；店长十五项全开。403 不会清 token，页面留在原地。

`mvn -o test` 全仓 348 个测试通过（新增 `SysUserServiceTest` 8 个、
`ProfileControllerTest` 2 个）。

## 十三期：账号菜单与头像

十二期把权限收紧了，但界面上「我是谁」还散在两处：侧栏底部一行小字，加每页右上角
一颗「退出」按钮。十六张页面各抄一遍，改一处得改十六处。这一期收成右上角一个入口。

### 交互

右上角是一个药丸形按钮：圆形头像 + 姓名 + 折角。点开下拉三项：

| 项 | 行为 |
| --- | --- |
| 更换头像 | 直接起文件选择框，选完立刻上传，头像就地换掉 |
| 切换账号 | 清会话并重载页面，回到登录框，提示「已退出，请用其他账号登录」 |
| 退出登录 | 同上，提示「已退出登录」 |

侧栏底部那块登录人卡片整块删掉；十六页的「退出」按钮全部删掉。

### 头像

`sys_user` 加 `avatar_path`（相对 `moxi.upload.dir`），空表示用姓名首字。
上传 `POST /admin/profile/avatar`，读回 `GET /admin/profile/avatar`。

四个取舍：

1. **只认登录人，不接受 userId。** 入参只有 `MultipartFile`，员工 id 从
   `Authentication` 查出来。否则任何人改一下请求就能换掉别人的头像。
2. **头像不走静态路径。** 挂在公开目录上，谁拿到链接都能按员工 id 猜。
   页面带 JWT 取，`fetch` 拿 blob 再塞进 `<img>`，浏览器地址栏里看不到可分享的图链。
3. **回真实 Content-Type。** 允许 PNG/JPG/WEBP，全按 `image/png` 发出去
   会让浏览器按错的格式解码（Safari 直接显示破图）。`AvatarImage` 把字节和类型一起带回来。
4. **换头像删旧图。** 文件名带时间戳，同一人只留一张；`avatar_path` 变了就
   `ImageFiles.deleteQuietly` 掉旧的，不然上传几次磁盘上就堆一串没人引用的图。

### 抽了 `ImageFiles`

门店收款码（六期）和头像都要「校验后缀 → 校验大小 → 落盘 → 读回带类型」。
两份实现迟早一份忘了校验，抽成 `moxi-system/.../support/ImageFiles`：
`store()` / `read()` / `deleteQuietly()`，`read` 里带 `startsWith(root)` 的越界校验，
防止 `avatar_path` 被写成 `../../etc/passwd` 之后读出系统文件。

### 前端为什么改 `shell.js` 而不是每页写

外壳相关的三件事——窄屏抽屉、登录人渲染、账号菜单——都归 `shell.js`。
十六页只留一个 `<div class="right" id="pagebarRight"></div>` 空容器，由它注入。
老页面（`cashier` / `appointments` / `schedule` / `report` / `commission`）各自复制过一份
`logout(silent)`，签名还不一致，所以退出统一走 `shell.js` 的 `signOut()`：
清五个 sessionStorage key 再 `location.reload()`，不调各页那份，免得漏 key。
重载前把提示语写进 `sessionStorage['moxi.flash']`，下次 init 补一条 toast——
不然点完「退出登录」页面一闪，用户不知道是自己点出来的。

### 窄屏

`max-width:900px` 时侧栏变抽屉；`max-width:560px` 时账号只留头像，姓名让给页面标题。
顺带把副标题前面的竖线在窄屏藏掉——副标题都收起来了，那根竖线就成了标题尾巴上的刺。

### 验证

`admin` 上传 PNG 后 `GET /admin/profile/avatar` 回 `200 image/png`，
`/admin/profile/me` 的 `avatarVersion` 从 `null` 变成 `avatar/avatar-1-…png`；
换一张图后旧文件从磁盘消失；未登录取头像 401；账号被删后取头像走业务异常翻 404，
不是 NPE 变 500。浏览器实测店长、技师、收银员三种账号，头像与菜单三项均正常；
技师上传后刷新仍在；窄屏 430px 下抽屉、头像、菜单都正常。

`mvn -o test` 全仓 348 个测试通过（`ProfileControllerTest` 由 2 个增到 6 个）。

## 十四期：页头标签条

左侧导航点一次就整页重载，想对照着看「订单」和「报表」只能靠浏览器后退，
退着退着就乱了。这一期在页头标题右边排一行标签，开过的页面都留在那里，点着换、点 × 关。

### 做法

标签由 `shell.js` 统一注入，十六页不用改一行：`initTabs()` 在 `.pagebar` 里、
`#pagebarRight` 之前插一个 `<nav class="tabstrip">`，页面自己只留页头标题。

- 标签存在 `sessionStorage['moxi.tabs']`，关掉浏览器标签页就清空——
  这是当天的临时工作区，不该跟账号一起长期留着
- 标题不另维护一张「路径→名称」表，直接取页面自己的 `.pagebar h1` 文本；
  改名只改一处
- 概览固定第一位、不给关闭按钮：标签全关光了总得有个落脚处
- 关掉当前页就退回左邻，关掉别的页就地重渲染，不重载
- 换账号登录后，上一位留下、当前角色进不去的标签要跟着消失，
  过滤走 `MOXI_ROLE.pageAllowed`，与左侧导航用同一套规则

### 一处容易漏的地方

退出登录的清理列表（`signOut()`）里也要加 `'moxi.tabs'`。不清理的话，
换一个角色登录进来，页头上还挂着上一位的标签——虽然点进去会被权限拦回去，
但等于把「上一位看过哪些页」泄露给了下一位。

### 窄屏

`max-width:900px` 时标签条换行到标题下面一行（`order:10;flex-basis:100%`），
高度压到 26px；否则标题、标签、头像挤在 64px 的页头里互相顶。
标签多了横向滚动，滚动条藏掉，当前标签用 `scrollIntoView` 自己滚进来。

### 验证

浏览器实测：标签按访问顺序累积（今日概览 / 订单 / 充值中心 / 会员 / 经营报表）；
点标签能换页；关非当前标签原地重渲染；关当前标签退回左邻（收银台 → 今日概览）；
技师角色下塞进去的 `/report.html` 标签会被过滤掉；430px 窄屏下标签条换行正常。
十六页都有 `.pagebar`，都能注入。

## 十五期：跳页顿挫修复

点侧栏换页时会先闪一下登录卡片，再被主界面盖掉。原因是 HTML 里 `#gate` 默认可见、
`#app` 默认隐藏，两者要等页面脚本跑完才互换；而 `app.js` 的 `bootPage()` 在互换之前
先 `await` 了一次 `/admin/profile/me`，网络往返这段时间登录框就一直亮着。

另外标签开到十几个时，「经营报表」这种四字标题会被挤成竖排两行，页头从 64px 跳到 87px，
整页内容跟着往下弹一次——这是 CLS 的主要来源。

### 做法

**首帧前标记登录态。** `role-guard.js` 是唯一写在 `<head>` 里的脚本，赶在首帧之前给
`<html>` 打 `authed` 类（只看 `sessionStorage` 里有没有 token，不请求后端）：

```js
function markAuthed() {
  var t = '';
  try { t = sessionStorage.getItem('moxi.cashier.token') || ''; } catch (e) { t = ''; }
  document.documentElement.classList[t ? 'add' : 'remove']('authed');
}
markAuthed();   // 脚本在 <head>，比 <body> 先跑
```

`shell.css` 补两条规则，写在 `.app[hidden]` 之后，同权重靠顺序压过它：

```css
.authed .gate{display:none}
.authed .app{display:grid}
```

标错了也不会露出别人的数据：token 是假的，首个接口就 401，`logout(true)` 会把 `authed`
摘掉、登录框重新出现。所以 `logout()` 和 `enterApp()` 里都要补一句
`if (window.MOXI_ROLE) MOXI_ROLE.markAuthed();`——`app.js` 一处、五个老页面各一处
（收银台、报表、排班、预约、提成，它们不走 `app.js`，各自复制过一份 `logout`）。

**页头拆成两排，标题固定。** 挤在一排时标签一多就把右上角账号顶出屏幕，标题也被
压着换行。现在 `.pagebar` 是 `flex-wrap:wrap`，第一排只放标题、店名、账号
（`h1` 和 `.sub` 都是 `white-space:nowrap;flex:0 0 auto`，永远不换行不收缩），
标签条用 `order:10;flex:1 0 100%` 独占第二排，溢出只在它自己那行里横向滚动。
页头高度写死 `min-height:69px`：标签条是 `shell.js` 跑起来才插进 DOM 的，
不预留这一行的话页头会从 42px 突然长到 69px，内容又跳一次。
标签高 24px、头像 26px，比原来各收 4px/2px，两排压下来总共 69px。

### 验证

浏览器实测：拦掉 `/app.js` 和 `/shell.js` 后打开 `report.html`，首帧就是
`authed=true / gate:none / app:grid`——不再依赖任何脚本执行完才不闪。
退出登录后 `authed=false / gate:grid`；重新登录后恢复。
页头拆成两排后：第一排 `h1` 高 28px（`--fs-title` 22px），第二排标签条高 26px、
标签 24px，页头总高 69px；16 个页面逐个量过都是 69px，第一排与第二排左边缘都在
x=262，对齐。开满 13 个标签时标签条 `scrollWidth` 928 > 可视宽度，只在自己那行滚动，
标题和账号纹丝不动。拦掉 `/shell.js`（标签条不注入）页头仍是 69px，不再有那一下跳动。
430px 窄屏页头 73px，两排结构不变。379 个后端测试全通过（纯前端改动，未触碰 Java）。

## 十六期：权限维护页

十二期把权限做成了真正的权限，但规则硬编码在 `SecurityConfig` 里——加一个角色、
调一条规则都要改代码发版，而 `sys_role_permission` 那张表一直空着。这一期把规则
搬进表，并做出能改它的页面。

### 权限目录

`moxi-system/.../support/PermissionCatalog.java` 是唯一一份权限清单，26 条，
每条带编码、中文名、分组、对应页面、一句说明：

```java
public record Permission(String code, String name, String group, String page, String note) {}
```

分四组：门店 9 条、客户 4 条、经营 3 条、系统 10 条。`page` 为 `null` 表示纯接口权限
（例如 `points.adjust`：没有独立页面，只是会员详情里的一个按钮）。
`SecurityConfig` 不再写角色名，一律 `hasAuthority("PERM_" + 权限码)`，
`JwtAuthenticationFilter` 每请求查库取该角色的权限码，同时挂上 `ROLE_xxx` 与 `PERM_xxx`。

**为什么每请求查库**：权限改了要立即生效。token 里带权限快照的话，撤权之后那人
还能用旧 token 干到过期为止，最长两小时。

### 管理员不可改

`RolePermissionServiceImpl` 里 `ADMIN` 恒返回全量、`save()` 直接抛
「总部管理员的权限固定为全部，不能修改」。页面上那一列画成只读、勾选框 `disabled`。

**理由不是「管理员特殊」**：能改管理员权限的人，就能把管理员的权限勾掉；
勾错一次之后没有任何账号有权限再改回来，只能进数据库手改。
这是唯一一处宁可牺牲灵活性也要保住的入口。

### 空表兜底

表里查不到某角色的行时，`codesOf()` 返回 `defaultsOf(roleCode)`——就是迁库之前
`SecurityConfig` 里那份硬编码矩阵。**空集合会让所有人立刻失权，比用默认值危险得多**，
而老环境升级上来没跑 v8 脚本是常态。表里只要有行就以表为准，不再拿默认值盖回来。

### 前端不再抄权限表

`role-guard.js` 原来的 `PAGES_BY_ROLE` 是第二份权限表，和后端各写一遍，
改一处忘一处就出现「菜单里有、点开 403」。现在：

| 接口 | 作用 |
| --- | --- |
| `MOXI_ROLE.can(code)` | 有该权限码吗；还没拿到清单时放行（后端会挡） |
| `MOXI_ROLE.codes()` | 当前账号的权限码清单 |
| `MOXI_ROLE.setPermissions(pages, codes)` | 把 `/admin/permissions/mine` 的结果写进缓存 |
| `MOXI_ROLE.refreshPermissions()` | 向服务端要一次真值，纠正本地缓存 |
| `MOXI_ROLE.clearPermissions()` | 退出登录时清掉，避免换账号沿用上一位的菜单 |

跳页流程是「先按缓存画、再要真值纠正」：缓存命中时首帧就有正确菜单，不用等网络；
缓存和真值不一致时（店长刚改了权限）这一次纠正就把菜单改对。
`PAGES_BY_ROLE` 只留作拿不到服务端结果时的兜底。

`app.js` 的 `enterApp()` 改成 `applyNav(); refreshPermissions(); guardPage()`；
`logout()` 补了 `clearPermissions()`——不清的话换账号登录会沿用上一位的菜单，
看着像「新账号有了不该有的权限」。

### 一处必须放行的接口

`GET /admin/permissions/mine` 走 `authenticated()`，不能挂 `permission.manage`。
它是每个页面进来都要拿的菜单清单，挡掉的话收银员打开任意一页都只剩兜底菜单
（实测就是这样：改之前收银员 `mine` 返回 403，侧栏退回 `PAGES_BY_ROLE`）。
矩阵本身（`GET /admin/permissions`）和保存、重置仍要 `permission.manage`。

### 迁移脚本的排序规则坑

`db/migration_v8_role_permission.sql` 用存储过程逐条 `CALL grant_permission(...)` 写入
店长 26 条、收银员 18 条、技师 6 条（管理员不落库）。第一版直接写
`WHERE role_code = p_role_code`，本机报错：

```
ERROR 1267 (HY000): Illegal mix of collations
(utf8mb4_0900_ai_ci,IMPLICIT) and (utf8mb4_unicode_ci,IMPLICIT) for operation '='
```

存储过程参数跟的是连接/建库的默认排序规则，表列是另一套。两边显式 `COLLATE
utf8mb4_unicode_ci` 才比得上（选 `unicode_ci` 而不是 `0900_ai_ci`：前者 5.7 与 8.0 都有）。

### 会员详情补了人工调积分入口

后端 `POST /admin/points/{memberId}/adjust` 七期就有，但十六个页面里没有任何入口。
现在会员详情抽屉的「积分记录」右上角有「人工调整」按钮，只在有 `points.adjust`
时出现（店长以上；技师与收银员看不到）。

弹窗两个字段：调整分数（加 100 填 100、扣 50 填 -50）、原因（必填）。
**原因必填**：这条记录会进会员的积分流水，对账时靠它说明白。
扣成负数由后端拒绝，页面把原话显示出来（实测扣 1000000 分时提示
「积分不足，当前 120 分，要扣 1000000 分」，按钮恢复可点，不会卡死）。

### 验证

`mvn -o test` 全仓 405 个测试通过（新增 `RolePermissionServiceTest` 14 个、
`PermissionControllerTest` 12 个）。服务实跑（本机 3306 + 8081）：

- 管理员 `GET /admin/permissions` → `catalog 26 / roles [ADMIN locked=true, 其余 false] /
  matrix {ADMIN:26, STORE_MANAGER:26, CASHIER:18, THERAPIST:6}`
- 收银员 `GET /admin/permissions/mine` → 200，18 个码 / 11 个页面；
  `GET /admin/permissions` → 403，`GET /admin/staff` → 403，`GET /admin/orders` → 200
- 给技师加 `report.view` 后**不重新登录**，技师同一 token 请求
  `/admin/report/summary` 立刻从 403 变 200；`POST .../reset` 之后又变回 403
- 技师导航只剩「概览 预约 排班 消息 会员 项目」六项；撤掉 `member.view` 后刷新，
  「会员」当场消失；直接敲 `/members.html`、`/permissions.html` 被弹回 `/index.html`
- 权限页布局与其余 16 页一致：页头 69px、`h1` 在 x=262、`.wrap` 在 x=260 宽 996；
  表格 26 行 × 4 列共 104 个勾选框，其中管理员那 26 个 `disabled`
- 勾掉一格 → 该行左侧出现金色竖条、保存按钮变「保存（1 个角色）」；
  保存后 toast「已保存，收银员 的权限立即生效」，行标记与按钮状态复位；
  「恢复默认」先弹确认，确认后库里收银员回到 18 条

## 十七期：会员建档与开卡入口

### 会员只能靠扫码自建，是个断头路

`mbr_member` 的 `openid` 是 `NOT NULL` 且唯一，而建档的唯一入口是
`AppAuthController` 里那句「`findByOpenid` 为 null 就 `create`」——也就是说
**顾客不扫码，系统里就没有这个人**。但开卡、收银开单、积分都挂在 `memberId` 上，
顾客站在柜台前报了手机号，店员却只能先让人家扫码。新客没装小程序、老年人不会扫码，
当场就卡住。

补了 `POST /admin/members`，body `{phone, levelId}`：

- 手机号按 `1[3-9]\d{9}` 校验，格式不对回 `400 手机号格式不正确`
- 同一手机号已存在回 `1001 该手机号已建档，会员号 #<已有 id>`——带上已有会员号，
  店员才好把顾客领到正确的档案上，而不是只说一句「重复了」
- `openid` 造占位值 `staff:<手机号>`。**为什么不是空串**：该列 `NOT NULL` + 唯一，
  空串会让第二个前台建档的人直接撞唯一键。前缀带冒号，微信真 openid 是
  `o` 开头的 28 位，撞不上。顾客之后扫码登录并绑定手机号时，会把占位档案的业务数据
  并进真 openid 那份再删掉占位档案（见十九期）
- `levelId` 不传按 0（普通会员），之后按累计消费自动升

权限上归 `member.manage`（`SecurityConfig` 里补了一条 `POST /admin/members`）。
建档本身不动钱，但档案是所有权益的挂靠点，和开卡同一岗。

### 会员页的两个入口

- 工具栏右上「新增会员」→ 抽屉两个字段（手机号、初始等级）。建完**直接打开这个人的
  详情抽屉**，省得店员再去列表里翻一遍。只读岗看不到这个按钮（`MOXI_ROLE.can('member.manage')`）
- 详情抽屉「持卡」区右上「开卡」→ 列在售卡项（`GET /admin/member-archive/openable-cards`），
  选中卡项自动带出实收金额：次卡带售价、储值卡带**到账金额**（`faceValue`），
  提示里把两个数都写出来，免得店员把「充 1000 到账 1100」的 1100 当售价收

空态文案也从「顾客首次扫码进小程序时会自动建」改成
「点右上角「新增会员」用手机号先建一份，顾客扫码后会自动认回」——
原来的文案在告诉店员「你没法建」，现在能建了。

### 验证

全仓 405 个测试通过（新增 `MemberServiceTest` 4 个、`MemberControllerTest` 2 个）。
服务实跑（本机 3306 + 8081）：

```
POST /admin/members {"phone":"13900001111","levelId":1}
→ {"code":0,"data":{"id":2132326540277637121,"phone":"13900001111","levelId":1}}
POST /admin/members {"phone":"13900001111"}
→ {"code":1001,"message":"该手机号已建档，会员号 #2132326540277637121"}
POST /admin/members {"phone":"12345"}
→ {"code":400,"message":"手机号格式不正确"}
POST /admin/member-cards/members/<id>/open?cardId=1&paidAmount=1080
→ 次卡开成功，totalTimes=10 / remainingTimes=10 / expireTime=2027-12-14
GET /admin/member-archive/<id>
→ cardCount=1, activeCards=1, remainTimes=10
```

建档接口只回 `id/phone/levelId` 三个字段，占位 openid 不露给页面（有单测盯着）。
测试数据已从库里清掉。

## 十八期：会员卡到期状态落库

`MemberCardStatus` 里 `EXPIRED(3)` 早就定义了，前端 `members.html` 也早就备好了
「已过期」的文案和配色——但**全仓库没有任何代码写过这个状态**。结果是卡过期后
在列表上一直显示「生效」，扣次时才被 `requireActiveCard` 拦下报「会员卡已过期」，
两处对不上。库里实测就有一张：`艾灸 10 次卡`，`expire_time=2026-12-13`，
`status` 仍是 1，还剩 7 次。

到期没有事件可挂——时间到了就是到了，没人来触发。只能定时扫表：

- `MemberCardMapper.expireOverdue()`：一条 SQL 改完，
  `WHERE status = 1 AND expire_time IS NOT NULL AND expire_time < NOW()`。
  不逐张查出来再回写；没有 `expire_time` 的卡（储值卡）天然不受影响。
- `MemberCardService.expireOverdueCards()`：透出处理张数。
- `moxi-account/src/main/java/com/moxi/account/task/CardExpireScheduler.java`：
  每小时扫一次（`fixedDelay = 3_600_000L`，`initialDelay = 120_000L`）。
  到期判断精确到分钟，一小时内的延迟对业务没有影响。

顺带修了档案统计口径：`remainTimes` 原来把所有卡的剩余次数加起来，
过期卡上的次数也算进去，于是「生效卡 0 张」和「剩余 7 次」同时出现在页面上。
现在只加生效卡。**余额不按状态过滤**——储值卡即使过期，里面的钱仍是顾客的，
从「卡内余额」里扣掉等于让这笔钱凭空消失，柜台上对不上账。

实测（本机 8081）：

```
重启前：acc_member_card id=2130907849098993666 status=1 expire_time=2026-12-13 14:09:57
启动 2 分钟后日志：会员卡到期处理：1 张卡置为已过期
DB：同一条 status=3，另一张无到期时间的储值卡 status 仍为 1（未被误伤）
GET /admin/member-cards/members/1 → 次卡 status=3；储值卡 status=1 balance=5022.00
GET /admin/member-archive/1 → cardCount=2 activeCards=1 remainTimes=0 cardBalance=5022.0
```

`remainTimes` 从 7 变成 0 正是这次要修的效果；`cardBalance` 保持 5022 也是对的。

## 十九期：扫码认回柜台档案（并档）

十七期让店员能用手机号先建档，当时的设计是「顾客扫码后 `bindPhone` 按手机号认回
同一份档案」。真跑一遍发现根本认不回，而且错得很难看：

```
POST /admin/members {"phone":"13512345678"}          → id 2132331465988583426，openid staff:13512345678
POST /app/auth/login {"code":"newguy"}               → id 2132331466659692545，openid mock-openid_newguy，phone 空
POST /app/member/me/phone {"phone":"13512345678"}    → {"code":1001,"message":"手机号已绑定其他会员"}
GET  /app/member/me                                  → phone 空、points 0、balance 0.00
```

原因两层：

1. `login` 只按 `openid` 查人。柜台建档的占位 openid 是 `staff:<手机号>`，
   顾客的真 openid 永远查不到，于是当场又新建一份空档案——**系统里有了两个人**
2. 绑手机号时撞 `uk_mbr_member_phone` 唯一键，报「手机号已绑定其他会员」。
   顾客眼里就是「我的卡凭空没了」，柜台眼里是「这号怎么绑不上」

### 怎么并

两份档案都留着没用，必须并成一份。保留**真 openid 那份**：

- 卡、订单、流水都挂在占位档案上，要搬过来
- 但反过来保留占位档案的话，顾客下次扫码登录又会新建一份空档案，等于白并一次
- 真 openid 那份才能让下次登录找得到人

`MemberMergeMapper` 用裸 SQL 按 `memberId` 搬十张表：会员卡、充值、消费流水、
预约、核销、提成、积分流水、订单、站内信。`msg_notice` 有
`uk_msg_notice_dedup(notice_type, biz_no, member_id)`，两份档案可能各有一条同
类型同业务号的提醒，直接搬会撞键，所以先 `dropDuplicateNotices` 丢掉重复的那条——
丢一条重复提醒，好过整笔合并失败。

搬完 `removeById` 删掉占位档案（腾出手机号唯一键），再把积分取两边较大值、
等级取较高、余额相加写回保留的那份。

### 三个出口

- `bindPhoneOrMerge(memberId, phone)` 返回 `BindResult(member, merged)`，
  `merged=true` 表示「这个号原先被柜台建档占着，卡已经找回来了」——
  前端要能提示这句，而不是默默换了个身份
- 手机号属于**另一个真实会员**时仍然抛 `PHONE_EXISTS`，这是真冲突不能并：
  两个活人的卡不能混一起
- 号码本来就是自己的，重复调用是幂等的，`merged=false`

### 顺手补的越权

原接口 `POST /app/auth/{memberId}/bindPhone` 的 `memberId` 来自路径，没有和登录态
比对——任何登录用户都能给别人的档案绑手机号，等于能把别人的卡认到自己名下。
改成 `POST /app/auth/bindPhone`，会员号从 `@AuthenticationPrincipal` 取。
老路径现在回 404。

### 验证

422 个测试通过（`MemberServiceTest` 新增 6 个覆盖并档各分支）。服务实跑：

```
POST /admin/members {"phone":"13512345999"}                  → id 2132333141684334593（占位档案）
POST /admin/points/2132333141684334593/adjust {"delta":50}   → 该档案 50 分
POST /app/auth/login {"code":"mergeprobe"}                   → id 2132333141759832066（真 openid）
POST /app/auth/bindPhone {"phone":"13512345999"}             → {"merged":true,"memberId":2132333141759832066}
GET  /app/member/me                                          → phone 13512345999、points 50
```

库里只剩一份档案（`openid=mock-openid_mergeprobe`），占位档案已删，
积分流水 `member_id` 已改到保留的那份。再扫一次码仍是同一个 `memberId`；
拿另一个真实会员去绑这个号回 `1001`；老路径回 404。测试数据已清掉。

## 二十期：会员档案可改

十七期建档、十九期并档之后，档案本身还是只读的：手机号录错一位改不了，
等级只能靠累计消费自动升。门店给老顾客送个等级、顾客换号（旧号注销了），
两个都得有入口。

`PUT /admin/members/{id}`，body `{phone, levelId}`，两个都可空、只改传了的那个：

- 手机号改成**别人在用的号**回 `1001 手机号已绑定其他会员`——两个活人不能共用一个号，
  这和十九期并档是两件事：并档只针对 `staff:` 占位档案，真会员之间不并
- 占位档案（`openid` 是 `staff:旧号`）改号时把占位 openid **一起换掉**。
  不换的话旧号将来分给新顾客建档时会撞 `openid` 唯一键，建档直接失败
- 真 openid 是微信给的，跟手机号无关，不动
- 传了手机号但和原值一样时跳过查重，省一次往返

会员详情抽屉加了「改档案」按钮：手机号原值先填进去，提交前先按
`1[3-9]\d{9}` 校验一遍，不靠后端兜。只传真正改了的字段。

权限归 `member.manage`：改等级等于改这个人享受的折扣，和开卡同一岗。

### 验证

432 个测试通过（`MemberServiceTest` 新增 8 个、`MemberControllerTest` 新增 2 个）。
服务实跑：

```
POST /admin/members {"phone":"13600001111"}        → id 2132345317157388289
PUT  /admin/members/<id> {"phone":"13600002222"}   → phone 已改
PUT  /admin/members/<id> {"levelId":2}             → levelId 2
PUT  /admin/members/<id> {"phone":"13800000001"}   → 1001 手机号已绑定其他会员
PUT  /admin/members/<id> {"phone":"12345"}         → 400 手机号格式不正确
```

库里 `openid` 已从 `staff:13600001111` 变成 `staff:13600002222`。测试数据已清掉。

## 二十一期：微信订阅消息通道

消息中心早就分「通道」了，但只有站内信真能发出去；微信那条一直是空壳，
消息排进队列就卡在「待发送」不动。这期把它接上。

`WeChatSubscribeSender` 按消息类型取模板 id，调 `cgi-bin/token` 拿 access_token
（缓存到过期前 200 秒），再调 `cgi-bin/message/subscribe/send`。三处容易出问题的地方：

**没绑微信的人不该算「发送失败」。** 顾客可能是柜台建档的，库里只有
`staff:13800000000` 这种占位 openid，微信不认识它，硬发只会拿回 `40003`。
把这种消息打成失败态，管理员得一条条点「重新排队」，而重排还是发不出去。
所以这里抛的是 `ChannelUnreachableException`——「这条路走不通」而不是「消息有问题」。

**调度器收到它就改发站内信。** `dispatchDue` 里这个 catch 必须写在
`catch (RuntimeException)` **前面**，否则会被父类吃掉、还是记失败。
降级时 `switchChannel(id, "INAPP")` 把通道改掉并清空失败原因，再用站内信发一次。
站内信是落库即送达，顾客下次打开小程序就能看到，所以这条算送到了、`sent++`。
`switchChannel` 带 `send_status = 0` 条件，多实例下只有一方能改成功，
改不动的直接跳过，不重复发。

**模板 id 缺失按条报错。** 通道开着但某类消息没配模板，就写清「消息类型「XXX」
还没配订阅消息模板 id」记进失败原因，而不是整条通道停摆——门店可能只订阅了预约提醒。

消息中心加了「发送通道」筛选（站内信 / 微信订阅 / 短信）。后端
`NoticeQueryMapper.selectViews` 早就支持 `channel` 条件了，只差前端拼参数。
筛选条因此从四列变五列，`app.css` 补了 `cols-5` 与两处窄屏规则。

### 验证

448 个测试通过（`WeChatSubscribeSenderTest` 12 个、`NoticeServiceTest` 新增 2 个）。
新增用例覆盖：占位 openid 抛降级异常且不碰网络、降级到站内信算送达、
降级被别的实例抢走时不重复发。

## 二十二期：次数用尽提醒

`ReminderGenerator` 的类注释一直写着「生成三类提醒：预约前一天、次卡 7 天内到期、
次卡次数用完」，实际只实现了前两个。`CARD_EXHAUST` 这个类型在表注释、`NoticeView`、
消息页筛选下拉、首页类型映射里都有，就是没有任何代码会生成它——一个从来没有消息的
类型挂在界面上，等于骗人。这期把第三个补上。

**不用自己算余次。** 「用完」是扣次那一刻由 `MemberCardMapper.deductTimes` 顺手把
`status` 置 2 的（`status = CASE WHEN remaining_times - #{times} <= 0 THEN 2 ELSE status END`），
所以扫描条件就是 `status = 2`，不必重算一遍，也不会和扣次口径打架。

**储值卡要说「余额」不是「次数」。** 储值卡余额扣到 0 同样是 `status = 2`，跟次卡共用
一个状态值。如果文案统一写「次数已用完」，持储值卡的顾客会看懵。所以按 `cardType`
分支：`STORED` 写「储值卡余额已用完，可到店充值后继续消费」，其余写
「次卡次数已用完，可到店续卡后继续使用」。

**一张卡一辈子只提醒一次。** 撤销核销（`addTimes`）会把 `status` 从 2 改回 1，之后再扣完
又会变 2，按状态扫就会反复扫到同一张卡。这里不额外记录「提醒过」，靠
`uk_msg_notice_dedup (notice_type, biz_no, member_id)` 唯一键兜住——`createIfAbsent`
撞键返回 null，计数不增加。核销退次是纠错操作，本来就少见，真退次了再充再扣完，
顾客也不该收到第二封「您用完了」。

`NoticeController.generate()` 的返回体加了 `cardExhaust`，`NoticeScheduler` 每小时那次
也一并调用，消息页的生成提示改成三段。

### 验证

451 个测试通过（新增 `ReminderGeneratorTest` 3 个）。真服务跑了一遍：造两张
`status = 2` 的卡（一张次卡一张储值卡），`POST /admin/notices/generate` 返回
`{"cardExhaust":2,...}`，两条消息文案分别正确；再调一次返回 0，唯一键挡住重复；
`dispatch` 推出去 `sent=2`，库里两条都变 `send_status=1`。测试数据已清理。

## 二十三期：修「消息永远发不出去」

查接口覆盖时顺手验了一个边界：`POST /admin/notices` 不带 `planTime` 建一条消息。
接口返回 200，库里也落了行，但 `plan_time` 是 `NULL`。而 `NoticeMapper.selectDue`
的筛选条件是 `send_status = 0 AND plan_time IS NOT NULL AND plan_time <= now`——
**这一行永远不会被任何一次投递扫到**。连调三次 `dispatch` 都是 `{"sent":0}`，
消息就静静躺在待发送里，界面上显示「待发送」，实际是死信。

`createIfAbsent` 里原本是 `notice.setPlanTime(request.getPlanTime())` 直接透传，
没给就留空。现在改成「没给就是现在发」：

```java
notice.setPlanTime(request.getPlanTime() == null ? LocalDateTime.now() : request.getPlanTime());
```

`selectDue` 的条件不用动——它要求非空是对的，定时提醒必须说清楚什么时候发。
问题在建消息这一侧没有兜底。三类自动提醒都显式设了 `planTime`，所以线上没暴露；
但手动建消息的路径一直是坏的。

### 验证

453 个测试通过（新增 `NoticeServiceTest` 两个用例：不给 `planTime` 时落到当前时间、
给了就原样保留）。真服务复验：同样的 body 再建一条，返回体里 `planTime` 是
`2026-12-14T14:32:33`，库里 `plan_time` 落值；`dispatch` 推出去 `sent=1`，
`send_status` 变 1、`send_time` 有值。测试数据已清理。

## 二十四期：订单退款闭环

退款接口 `POST /admin/cashier/orders/{id}/refund` 一直在，但只管三件事：校验金额、
累加 `refund_amount`、全额时作废提成收回积分。**它完全没碰会员卡**，于是有两个漏子：

- 卡项订单全额退款后，顾客手里那张卡还是「生效」状态，能继续核销——钱退了，次还在。
- 余额支付的单退款，钱只从账面上减掉 `refund_amount`，顾客储值卡里的余额一分没回来。

这两条都是「点了退款但钱和货没对上」，对账时会被当成系统吃钱。

### 卡作废：按订单反查，不猜

开卡时 `acc_member_card.order_id` 记了来源订单，所以反查是确定的：

```java
@Update("UPDATE acc_member_card SET status = 4, version = version + 1, "
      + "update_time = CURRENT_TIMESTAMP "
      + "WHERE order_id = #{orderId} AND status <> 4")
int refundByOrder(@Param("orderId") Long orderId);
```

`status = 4` 是「已退款」，带 `status <> 4` 条件是为了重复调用不重复计数。
只在**全额退款**时调用——部分退款顾客还得接着用卡，作废了反而是事故。

### 余额退回：按流水封顶，不按订单金额

余额支付的单可能已经部分核销过，按订单金额退会凭空多给钱。真正的依据是流水：
`acc_transaction` 里这一单的 `CONSUME_BALANCE` 扣了多少、`REFUND` 已经退了多少，
两者之差才是可退上限。

```java
// 消费流水记的是负数（-128），取绝对值才是「扣掉多少」
BigDecimal consumed = sumByBizNo(bizNo, "CONSUME_BALANCE").abs();
BigDecimal returned = sumByBizNo(bizNo, "REFUND").abs();
BigDecimal remain = consumed.subtract(returned);
BigDecimal actual = amount.min(remain);
```

`abs()` 不是防御性写法，是**必须的**：真实库里消费流水是 `-128.00`。第一版漏了它，
单元测试把消费流水 mock 成正数所以全绿，真服务一跑就现原形——`remain` 算成 `-128`，
直接判定「无可退」，钱没退回去订单却已经标成已退款。测试改成照抄真实符号后复现，
加 `abs()` 修好。**这期的教训是：mock 的数值符号要和真实库里一致，否则测的是假账。**

`addBalance` 顺带加了 `status = CASE WHEN status = 2 THEN 1 ELSE status END`：
余额被扣光时卡会置 2（已用完），退钱回来余额不为 0 了，状态得跟着活过来，
否则顾客卡里有钱却用不了。

### 不吞异常

`OrderServiceImpl.refund` 调 `refundBalance` 时**故意不 catch**。钱没退回卡里，
就不该把这单标成已退款——整个 `@Transactional` 回滚，让收银员重试。
相比之下收回积分那段的 `catch (RuntimeException)` 是有意的：积分是赠品，
收不回来不该拦住退款。

### 前端

`orders.html` 详情抽屉末尾加了退款块（`refundBlock`），没有 `cashier.operate`
权限的账号看不到按钮。点「发起退款」再开一层抽屉填金额与原因，默认全额。
金额超出可退上限时按钮直接置灰并写「最多只能退 ¥X」——比让后端报错再弹 toast 早一步。

提示文案明确了边界：**退款只记本店账目，支付宝收到的钱要另到支付宝后台原路退回。**
系统没有第三方退款接口（`moxi-pay` 的 `AlipayGateway` 只有支付没有退款），
写「已退款」而不说清楚，收银员会以为钱自动回去了。

### 验证

473 个测试通过（新增 `OrderServiceTest` 3 个、`MemberCardServiceTest` 5 个）。
真服务跑了四条路径：

- 余额单全退 128：`acc_transaction` 新增 `REFUND +128`，卡余额 5022 → 5150，订单变已退款。
- 余额单部分退 30：订单变「部分退款」，流水 `REFUND +30`，卡余额 +30。
- 超退拦截：已退 50 再退 100（上限 78）返回 400「退款金额超出可退上限」。
- 卡项单全退 1254：`acc_member_card.status` 由 1 变 4，日志打出「作废会员卡 1 张」。

测试数据已清理（订单状态与卡状态复位）。

## 二十五期：商品销售扣库存

### 问题

查库才发现：`ord_order` 里有 7 张 `order_type='GOODS'` 的订单，
而 `inv_transaction` 里只有 `SERVICE_CONSUME` 三条，一条 `SALE_OUT` 都没有。
`InvBizType` 早就定义了 `SALE_OUT`（销售出库）和 `REFUND_IN`（退货入库），
全项目零调用——**卖商品从来不扣库存**。

收银台 `cashier.html` 只在前端拦「已无库存」（`soldOut` 时按钮置灰），
后端 `createOrder` 完全不校验也不扣减。前端能改，接口不能指望前端。

### 三个改动点

**下单校验（`createOrder` → `checkStock`）**：商品明细逐行比对
`stockService.availableQuantity(storeId, skuId)`，不够就抛
「「艾条 10 支装」库存不足，当前可用 98.000，需要 200」。
这里**只查不扣**——未付款的单不该占着库存，否则顾客下单不付钱就把货锁死了。

**收款出库（`markPaid` → `deductGoods`）**：挂在 `markPaid` 里，
与 `openCards`、`accrueCommission`、`grantPoints` 同一层，
靠 `getBaseMapper().markPaid(...) == 0` 的状态机幂等天然防重复扣减。
按明细件数调 `stockService.deduct(..., InvBizType.SALE_OUT.name(), orderNo, ...)`，
remark 写「销售出库：艾条 10 支装」便于人工对账。

这段**不吞异常**：库存不够就不该把订单标成已付，整笔回滚让收银员重来，
比事后对账补库存便宜得多。

**退款回库（`refund` → `restoreGoods`）**：只在**全额退款**分支里调，
与作废会员卡、收回积分同一层。部分退款不处理——退几件说不清，
强行按金额比例折算件数只会造出半件商品。

这段**吞异常**（`catch (RuntimeException)` 只记 warn）：钱已经退出去了，
不能因为库存记录被删这种极端情况让退款回滚。与 `refundBalance` 故意不 catch
正好相反，两者判断标准是「哪一步错了更不可接受」。

### 为什么不是在下单时扣

下单扣、未付款取消再退回，要额外维护「预占库存」（`inv_stock.locked_quantity`
字段已存在但没用）。这层复杂度当前不值得：门店收银是「顾客站柜台前当场付」，
下单到付款只隔几十秒，中间被抢库存的概率远低于多一套预占逻辑出错的风险。
真要做线上商城时再补。

### 验证

473 个测试通过（`OrderServiceTest` 从 25 增到 29，新增 4 个：
下单库存不足拦截、收款按件扣减且卡项不扣、全额退款回库、部分退款不动库存）。

真服务跑通三条：

- 下单 5 件（库存 98）：订单创建成功，**库存仍是 98**（只校验不扣）。
- 确认收款 290 元：库存 98 → 93，流水 `SALE_OUT -5.000 98.000→93.000`。
- 全额退款 290：库存 93 → 98，流水 `REFUND_IN +5.000 93.000→98.000`。
- 下单 200 件（库存 98）：400「库存不足，当前可用 98.000，需要 200」，库存未变。

测试数据已清理（订单、流水删除，库存复位 98）。

## 二十六期：小程序前端

后端接口从二期就在，但一直没人调——「小程序」在仓库里只是个目录名。
这期把 `moxi-app-mini/` 从零建起来，会员真正能用手机看卡、买卡、买商品、约技师。

### 页面结构

底部四个 tab：首页 / 商城 / 预约 / 我的，其余是二级页。

| 页面 | 干什么 |
|---|---|
| `pages/index` | 会员卡概览（余额、剩余次数、生效卡数）、未读消息、下次预约、快捷入口；未登录显示登录引导 |
| `pages/shop` | 商品与卡项两个 tab，商品带搜索与分类横向条 |
| `pages/goods` | SKU 选择、数量加减、立即购买 |
| `pages/booking` | 7 天日期条、选项目、选技师、选时段、备注、提交 |
| `pages/appointments` | 我的预约，可取消 |
| `pages/cards` | 卡包，按生效中 / 已用完 / 已过期筛 |
| `pages/card` | 单卡详情 + 消费流水 |
| `pages/orders` | 我的订单，按状态筛 |
| `pages/order` | 订单详情 + 余额支付 |
| `pages/notices` | 站内信，点开即已读 |
| `pages/mine` | 资料、三格统计、菜单、退出登录 |
| `pages/login` | 微信登录 + 绑手机号 |

配色直接搬后台那套 CSS 变量（`--paper`/`--ink`/`--accent`），
会员在手机和柜台看到的是同一家店，不另起一套色。

### 三个踩过的坑

**`itemId` 传 SKU 不传 SPU。** 小程序下单走的是同一个 `OrderService.createOrder`，
`case "GOODS"` 里 `skuMapper.selectById(itemId)` 取价——传商品 id 会取不到 SKU
直接报错。价格由服务端定，前端传的 `price` 一律被忽略（实测传 `0.01` 仍按 58 元计）。

**状态码两边必须对齐。** 前端 `format.js` 原先的订单状态表把 2 写成「已完成」、
预约状态从 1 起算把 0 显示成「未知」，都是错的。权威值：

- 订单 `status`：`0` 待支付 / `1` 已支付 / `2` 部分退款 / `3` 已退款 / `4` 已取消
- 预约 `status`：`0` 待确认 / `1` 已确认 / `2` 已到店 / `3` 已完成 / `4` 已取消 / `5` 爽约

同一处错误还带出两个联动 bug：预约页「可取消」原先按 `status===1||2` 判断，
把已到店的单也给了取消按钮；首页「待赴约」计数漏了 `status=0` 的单。

**未登录曾经回 403 + 空响应体。** `moxi-app-api` 没配 `AuthenticationEntryPoint`，
Spring Security 默认给未认证请求回 403 且 body 为空；而 `request.js` 只认 401
来清 token 跳登录。结果会员登录过期后看到的是「请求失败」，
不是被引导重新登录。补 `AppAuthEntryPoint` 回 401 + JSON 后对齐。

### 一处后端真 bug

`AppHomeController.nextAppointment()` 原写
`if (a.getStatus() != 1 && a.getStatus() != 2) continue;`，
把 2（已到店）当成了「还没发生」，首页会一直挂着已经做完的单。
改为只认 `0` 和 `1`。

### 验证

全量 **500 个测试通过**（后台 152 + 小程序 49 + 其余模块），
小程序端新增 `AppAuthEntryPointTest`。

真服务（8082，`WECHAT_MOCK_OPENID=mock-openid` + `code=1` 登录成会员 1）跑通全链路：

- 买商品 2 件：传 `price:0.01` 被忽略，按 58×2=116 计；余额支付后订单 `status=1`、
  `payType=BALANCE`，储值卡 5022 → 4906，库存 98 → 96。
- 买卡 1080 元：支付后**自动开出新次卡**（剩 10 次、`status=1`、挂订单号）。
- 预约 15:00：该时段及相邻格子变 `available=false`「已被预约」；取消后 `status=4`。
- 取消别人的预约（id=1）：404「预约不存在」。
- 无 token / 坏 token：401 + `{"code":401,"message":"未登录或登录已过期"}`；
  `/app/catalog/**` 仍公开 200。

测试数据已清理（订单、流水、新开卡、预约删除，库存复位 98，余额复位 5022）。

## 二十七期：商品档案、新建入口与采购入库

### 问题

管理端之前只能看项目、卡项列表和上下架，**不能新建**；商品分类/SPU/SKU
完全没有管理入口，只能改库；库存页只能按单个 SKU 盘点调整，进货没有批量入口。

### 改动

**商品档案**：新增 `GoodsAdminController`（`/admin/catalog-admin/goods`）。

- 分类：`GET/POST/PUT/DELETE /categories`。名称不能空、不能重名；分类下还有商品时
  拒绝删除（提示「分类下还有 N 个商品，先移走再删」）。
- SPU：`GET/POST/PUT/DELETE /spus`，列表带 `categoryName`、`skuCount`、
  `minPrice/maxPrice`；删除 SPU 时 SKU 一起软删。
- SKU：`POST /spus/{spuId}/skus`、`PUT /skus/{id}`、`DELETE /skus/{id}`。
  售价/成本价不能为负；条码全店唯一（空条码存 null，不参与唯一）。
- 主图：`POST /spus/{id}/image` 复用 `ImageFiles`（png/jpg/jpeg/webp ≤4MB），
  换图时删旧文件（同一毫秒同名时跳过删除）；管理端 `GET /spus/{id}/image`
  带 JWT 用 blob 显示，小程序走公开的 `GET /app/catalog/goods/{id}/image`。

**Sku 实体补 `deleted`**：`goods_sku` 表早就有 `deleted` 列，实体却没这个字段，
软删的规格还会出现在库存、商品列表里，收银台也还能卖。补字段后所有查 SKU 的
地方（`GoodsCatalogServiceImpl`、`CatalogController`、`DashboardController`、
`InventoryController`、`CatalogAdminController`）都加了 `deleted=0` 过滤。

**项目/卡项新建**：`CatalogAdminController` 加 `POST /projects`、`POST /cards`、
`POST /cards/{id}`（改名/改价/改规则/整单替换可用项目范围）。项目编辑仍只支持
价格、时长、备注，改名等字段没放开，保持最小改动。

**采购入库**：`InventoryController` 加 `POST /admin/inventory/purchase`。
控制器方法上开 `@Transactional`——`StockService.increase` 每行自己有事务，
但整张采购单中途某行失败时，前面已加的库存不能留着。一次提交多行生成一个
`POyyyyMMddHHmmssSSS` 单号，逐行调 `stockService.increase(..., PURCHASE_IN, ...)`，
已删 SKU 返回 404「商品不存在，id=...」。

**越权修复**：`SecurityConfig` 原来只给 `POST /admin/catalog-admin/**` 配了
`CATALOG_MANAGE`，PUT/DELETE 落到「登录即可」——技师也能改项目、卡项、商品。
这期补上 PUT/DELETE 两条规则。

**小程序主图**：SPU 接口的 `mainImage` 是相对路径，`<image src>` 直接显示不出来；
`shop.js`/`goods.js` 拼 `api.BASE + '/app/catalog/goods/' + id + '/image'`。
app-api 的 `application.yml` 补 `moxi.upload.dir`，与管理端指向同一目录。

**页面**：`catalog.html` 加第三 tab「商品」（分类抽屉、商品抽屉：主图上传、
规格增删改、上下架、删除）和「新增项目/新增卡项」按钮与抽屉；
`inventory.html` toolbar 加「采购入库」抽屉（多行商品 + 数量 + 备注）。
只读角色隐藏这些按钮（`canEdit()`）。

### 踩过的坑

- **Sku 没有 deleted 字段**：表里有列、实体没字段，软删的 SKU 仍能被查到。
- **`Map.of().get(null)` 抛 NPE**：`categoryId` 为空时直接 `categoryNames.get(id)` 会炸。
- **主图相对路径**：管理端用 blob + JWT 取图没问题，小程序需要公开接口 + 拼 BASE。

### 验证

全量 **543 个测试通过**（admin-api 189、app-api 55，其余模块见 surefire）。
新增：`GoodsAdminControllerTest` 21 个、`AppCatalogImageControllerTest` 6 个、
`CatalogAdminControllerTest` +10、`InventoryControllerTest` +6。

真服务（8081/8082）+ curl + 浏览器点过：

- 分类新建/重名拦截/有商品拒删；商品新建带规格、改价、加规格、改规格、软删；
  主图上传后管理端 200 取图、小程序公开接口 200 取图；`GET /app/catalog/goods/{skuId}`
  404（按设计只认 SPU id）。
- 新建项目、新建卡项（带可用项目范围）、改卡项范围、采购入库多行生成单号、
  库存与流水同步；错误 SKU 404。
- 浏览器：商品抽屉/分类抽屉/新增项目/新增卡项/采购入库抽屉都能打开、提交成功，
  无控制台报错。

测试数据已清理（分类、商品、SKU、项目、卡项、范围、库存流水全部删除，
艾条 10 支装库存复位 98，测试上传图片删除）。

## 二十八期：小程序自定义底部 TabBar 动效

### 问题

小程序底部 Tab 栏原来是原生 `tabBar`，只有文字没有图标，切页也没有任何反馈；
用户发来一段动效参考视频，要求做出同款：切页时新图标从小点弹出回弹、
选中图标由线框变深色描边并自下而上灌入品牌色、选中文字加粗。

### 改动

- 新增 `moxi-app-mini/custom-tab-bar/`（`index.js/wxml/wxss/json`），
  `app.json` 的 `tabBar` 打开 `"custom": true`，list 补上 `iconPath/selectedIconPath`。
- 图标资产 `images/tab/`：每个 tab 三态 PNG（`xxx.png` 灰线框、`xxx-dark.png`
  深色描边、`xxx-fill.png` 深描边 + 品牌色 `#b4552f` 填充），由 SVG 经
  headless Chrome 透明背景渲染成 144×144，共 12 个。
- 动效：`.icon-wrap` 上 `tabPopA/tabPopB`（0.52s 弹性曲线：缩放 0.12→1.12→0.95→1.04→1，
  旋转 -42°→8°→-4°→2°→0）；`.liquid` 容器从底部向上长（0.5s，延迟 0.3s）裁出填充图，
  形成「液体灌入」；选中标签颜色变深、字重 600。两个同款 keyframes 交替，
  切 tab 时改 `tick-0/tick-1` class 名让 CSS 动画重新播放。
- 切换判定：`app.js` 的 `globalData.tabIndex` 记录当前 tab，组件 `sync(index)`
  只在 `prev !== undefined && prev !== index` 时让 `animTick + 1`；从子页面返回同一 tab
  不重播，首次进入也不播（默认就是填满的选中态）。
- 四个 tab 页 `onShow` 调 `this.getTabBar().sync(N)`；页面根节点加 `has-tabbar`，
  `app.wxss` 给底部留白 `calc(148rpx + env(safe-area-inset-bottom))`。
- `.gitignore` 忽略微信开发者工具生成的 `project.private.config.json`。

### 踩过的坑

- 自定义 tabBar 的样式隔离：组件里用 CSS 变量时补了 fallback，不依赖 `app.wxss` 是否穿透。
- `.liquid` 默认高度必须 100%：否则首次进入/不播动画时选中图标只有线框没有填充。
- 微信开发者工具会改动 `project.config.json` 的 setting 并生成私有配置，提交前要还原。

### 验证

- `node --check` 通过 6 个改动/新增 JS 文件。
- 用同一份 `index.wxss` 转 px 后在浏览器里按时间点冻结动画截图，逐帧确认
  「弹出回弹 → 自下而上填充 → 标签变深加粗」与参考视频节奏一致；初始态为满填充。
- 开发者工具内真机/模拟器效果需重新编译后确认。

## 下一步

- 微信支付对接（`moxi-pay` 的微信通道仍是桩实现）—— 门店暂时只用支付宝
- 微信订阅消息通道已接入（二十一期）：配 `MOXI_WECHAT_NOTICE_ENABLED=true` +
  `WECHAT_APPID`/`WECHAT_SECRET` + 三个 `WECHAT_TPL_*` 模板 id 即可开；
  没绑微信的会员自动降级发站内信
- 小程序前端已落地（二十六期）：`moxi-app-mini/` 共 12 个页面，
  覆盖看卡、买卡、买商品、约技师、订单与消息；微信支付通道仍缺，
  小程序端目前只能用**储值余额**支付，充值入口也还没做
- 管理端十六个页面已覆盖概览、收银、订单、预约、排班、会员、充值、项目、库存、报表、
  提成、消息、充值规则、会员等级、员工账号、门店资料
- 账号菜单已在右上角收口（十三期），头像上传、切换账号、退出登录都在里面；
  侧栏底部那块登录人卡片已删
- 页头标签条已上线（十四期），开过的页面可来回切换；会话级，关浏览器即清空
- 门店静态收款码（`payType=QRCODE`）已在收银台闭环：付款方式第五个按钮「门店码」，
  点收款直接走 `confirm-offline?payType=QRCODE`，收银员核对顾客到账后人工确认，
  日结按 `qrCodeAmount` 单独对账。它和支付宝的区别是**没有第三方回调**，全靠人眼确认，
  所以按钮文案写「顾客扫柜台上的门店收款码，确认到账后再点收款」，不叫「扫码收款」
  以免和支付宝通道混淆
- 门店收款码图片的上传/展示入口已补齐（`store.html` + 收银台弹窗），见六期
- 会员建档入口已补齐（十七期）：顾客不扫码也能用手机号建档，之后扫码按手机号认回；
  会员详情里能直接开卡
- 会员档案已可改（二十期）：手机号能改（换号、录错都能修）、等级能手动改，
  入口在会员详情抽屉的「改档案」
- 会员卡到期状态已落库（十八期）：每小时扫一次，把过期卡置为「已过期」，
  不再出现「列表显示生效、扣次报已过期」；档案「剩余次数」只算生效卡
- 扫码认回柜台档案已闭环（十九期）：绑手机号时把占位档案的业务数据并进真 openid
  那份再删占位档案，顾客不会再看到「卡没了」。**并档不可逆**，`dropDuplicateNotices`
  会丢掉重复的站内信，介意的场景要改成先人工确认
- 订单退款已闭环（二十四期）：卡项单全额退款会作废开出去的卡，余额支付的单按流水
  封顶退回储值卡。**系统没有第三方退款接口**，支付宝/微信收到的钱仍需到各自后台
  原路退回，管理端只记本店账目
- 商品销售扣库存已闭环（二十五期）：下单只校验不占货，收款成功才出库，
  全额退款自动回库。部分退款不退库存——退几件说不清，按金额折算会造出半件商品。
  库存没记录（`inv_stock` 无该 SKU）时收款会报错，新商品要先入库一次
- 商品档案/新建入口/采购入库已补齐（二十七期）：`catalog.html` 第三 tab「商品」
  维护分类、SPU、SKU 与主图，可新建项目/卡项；`inventory.html` 可批量采购入库。
  项目改名/分类/积分/提成字段仍只读；卡项删除还没有入口
