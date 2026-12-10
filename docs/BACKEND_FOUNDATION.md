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
| GET | `/cards`、`/cards/{id}` | 卡包 / 卡详情（越权返回 404） |
| GET | `/transactions` | 消费记录，limit 上限 200 |
| GET/POST | `/appointments` | 我的预约 / 发起预约 |
| POST | `/appointments/{id}/cancel` | 取消预约（越权 404） |
| GET | `/checkouts` | 到店消费记录 |
| GET | `/notices`、`/notices/unread-count` | 消息列表 / 未读数 |
| POST | `/notices/{id}/read` | 标记已读 |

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

`mvn test` — **138 个用例全绿**（`@Test` 注解数与 surefire 报告一致）。

按模块：appointment 37、app-api 20、marketing 17、order 15、account 13、
message 12、pay 9、admin-api 8、goods 5、member 2。

二期新增：提成 17（比例/固定/无规则/幂等/结算/区间校验/并发回滚）、
小程序 20（越权、参数校验、伪造字段、limit 夹取）、消息 12（幂等、抢占、
失败记录、未接入通道）、报表 7（缺省区间、倒置、门店透传）、核销 12
（含扣次无卡、负次数、卡不存在）、订单 15（含开卡张数、重复回调不开卡）。

三期排班新增 16 个（见下）。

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

## 下一步（三期剩余）

- 微信支付/支付宝真实对接（当前 `moxi-pay` 为桩实现）
- 微信订阅消息：实现 `NoticeSender` 的 WECHAT 通道即可接入
- 小程序前端（当前仅有后端接口）
- 排班的可视化日历（后端接口已就绪）
