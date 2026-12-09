# 校园优选 · 功能效果与界面展示

本文档整理了 **校园优选（Campus Scout）** 核心业务页面的实际运行界面、按钮交互反馈、中间件与数据库变化以及压测验证方式，方便在不搭建本地环境（MySQL / Redis / Kafka / Nginx / Python）的情况下快速了解项目全貌。

> [← 返回项目首页 README](../README.md) · [查看系统架构图](architecture.svg)

## 目录

1. [首页总览与校园热榜](#1-首页总览与校园热榜)
2. [商铺列表与 GEO 附近好店](#2-商铺列表与-geo-附近好店)
3. [商铺详情与限时秒杀代金券（交互 · 数据变化 · 压测）](#3-商铺详情与限时秒杀代金券交互--数据变化--压测)
4. [探店笔记详情与点赞社交](#4-探店笔记详情与点赞社交)
5. [LangGraph 智能客服与到店预约（多轮对话完整闭环）](#5-langgraph-智能客服与到店预约多轮对话完整闭环)
6. [手机号验证码登录与无状态鉴权](#6-手机号验证码登录与无状态鉴权)

---

## 1. 首页总览与校园热榜

**功能说明**
- 顶部提供城市切换、关键词搜索框、热门搜索快捷标签以及直达 **AI 智能客服** 与 **个人中心** 的入口。
- 中部为 10 大校园生活服务分类金刚区（现代渐变矢量图标）与「限时秒杀好券 / AI 选店与预约」双卡频道。
- 下方为双列瀑布流「达人探店精选」，支持按 `全部 / 美食 / 咖啡甜品 / 夜宵` 筛选、点赞互动与滚动加载。

**核心技术实现**
- 商铺分类接口 `GET /api/shop-type/list` 与热门探店流 `GET /api/blog/hot` 由 Spring Boot 提供，探店卡片上的点赞状态实时查询 Redis `ZSet`（`blog:liked:{blogId}`）。

<p align="center">
  <img src="home-preview.png" alt="校园优选首页总览" width="340" />
</p>

---

## 2. 商铺列表与 GEO 附近好店

**功能说明**
- 点击首页任意分类或搜索关键词进入商铺列表页，支持按商铺类型、距离（附近优先）、人气与评分进行排序筛选。
- 商铺卡片清晰展示实拍头图、综合评分、评价数、人均消费、所属商圈、精确距离与详细地址。

**核心技术实现**
- **附近商铺距离排序**：传入经纬度时，优先使用 Redis **GEO**（`GEOSEARCH shop:geo:{typeId}`）按距离计算并分页获取商铺 ID 与距离，再按 `ORDER BY FIELD` 回表 MySQL 补齐商铺详情。
- **IP 维度滑动窗口限流**：商铺查询接口挂载 `@RateLimiter(type = IP, window = 10, limit = 30)`，经由 Nginx 注入可信 `X-Forwarded-For` + `limiter.lua` 原子防刷。

<p align="center">
  <img src="screenshots/shop-list.png" alt="商铺列表与附近好店" width="340" />
</p>

---

## 3. 商铺详情与限时秒杀代金券（交互 · 数据变化 · 压测）

### 3.1 页面展示与点击「限时抢购」实时反馈

在商铺详情页中，系统同时展示普通代金券与 **限时限量秒杀券**。前端点击「限时抢购」后调用 `POST /api/voucher-order/seckill/{voucherId}`：
- **首次点击（左 → 中）**：通过全局与用户双维限流、`seckill.lua` 预扣库存并登记 Outbox 后，接口毫秒级返回全局唯一订单 ID，页面顶部弹出绿色提示 `抢购成功，订单id：482910562184937473`。
- **再次点击同一张券（右）**：`seckill.lua` 命中 `SISMEMBER seckill:order:{voucherId} {userId}`，直接拦截并返回 `不能重复下单` 红色警告，防止刷单与重复购买；若 10 秒内连续请求超过 5 次，则在进入业务前由 AOP 滑窗限流拦截返回 `HTTP 429`。

| 初始商铺详情与秒杀券 | ① 点击「限时抢购」成功反馈 | ② 再次点击触发「一人一单」拦截 |
| :---: | :---: | :---: |
| <img src="screenshots/shop-detail-seckill.png" alt="商铺详情与秒杀券" width="260" /> | <img src="screenshots/seckill-success.png" alt="秒杀抢购成功提示" width="260" /> | <img src="screenshots/seckill-duplicate.png" alt="一人一单防重提示" width="260" /> |

### 3.2 点击抢购后：Redis · Kafka · MySQL 数据状态变化

下图展示了用户点击「限时抢购」后，从 **Redis 原子预扣与 Outbox 登记** → **Kafka 三分区异步削峰** → **MySQL 单事务乐观锁扣减与唯一索引落库** 的完整数据变更过程：

![秒杀下单 Redis、Kafka 与 MySQL 数据状态变化](screenshots/seckill-data-change.svg)

实际联调时，可以通过以下命令直接观测各层数据的实时变化：

```bash
# 1. 查看 Redis 库存、已购用户集合与待发送 Outbox（发送确认后 Outbox 会被自动清空）
redis-cli GET seckill:stock:2
redis-cli SMEMBERS seckill:order:2
redis-cli ZRANGE seckill:kafka:outbox 0 -1 WITHSCORES

# 2. 查看 MySQL 秒杀券库存扣减与订单落库结果
mysql -u root -p -D campus_scout -e "
  SELECT voucher_id, stock FROM tb_seckill_voucher WHERE voucher_id = 2;
  SELECT id, user_id, voucher_id, status, create_time FROM tb_voucher_order WHERE voucher_id = 2 ORDER BY create_time DESC LIMIT 5;
"
```

### 3.3 优化效果对比与 JMeter 并发压测实录

改造前采用「同步分布式锁 + 直连 MySQL 查库存/下单」，高并发下受限于数据库行锁争用与串行 I/O；改造为 **「AOP 滑动窗口限流 + Redis Lua 原子预扣 + Outbox/Kafka 异步削峰」** 后，请求路径不再依赖 MySQL 写入，响应耗时大幅下降、吞吐量明显提升。

以下为 **1000 样本并发压测**（200 库存，`异常 80.00%` 为其余 800 次库存不足/防重请求被正常拦截）优化前后的 JMeter 聚合报告实测对比：

**优化前（同步加锁直连 MySQL）：**

![JMeter 聚合报告 - 优化前](screenshots/jmeter-before.png)

**优化后（Redis Lua 原子预扣 + 异步削峰落库）：**

![JMeter 聚合报告 - 优化后](screenshots/jmeter-after.png)

| 指标（1000 样本并发） | 优化前（同步落库） | 优化后（Redis + 异步削峰） | 提升幅度 |
| --- | :---: | :---: | :---: |
| **平均响应时间（Average）** | `497 ms` | **`176 ms`** | **↓ 64.6%** |
| **中位数（Median）** | `507 ms` | **`167 ms`** | **↓ 67.1%** |
| **95% 百分位延迟（P95）** | `723 ms` | **`302 ms`** | **↓ 58.2%** |
| **99% 百分位延迟（P99）** | `797 ms` | **`545 ms`** | **↓ 31.6%** |
| **最小 / 最大耗时** | `126 ms / 835 ms` | **`24 ms / 559 ms`** | 显著降低 |
| **吞吐量（Throughput）** | `1006.0 /sec` | **`1557.6 /sec`** | **↑ 54.8%** |

1. **自动化单元测试（无需外部环境即可验证 Outbox 与限流切面）**：
   ```powershell
   mvn -Dtest=VoucherOrderOutboxPublisherTest,RateLimiterAspectTest test
   ```
2. **JMeter 高并发秒杀压测**：
   - 准备多用户登录 Token（CSV 数据文件）配置在 HTTP Header Manager 的 `authorization` 字段。
   - 线程组设置为 `200 并发线程 / Ramp-Up 1s`，请求 `POST http://127.0.0.1:8080/api/voucher-order/seckill/{voucherId}`。
   - 预期验证结果：
     - 同一用户并发抢购仅成功 **1 次**，其余返回 `不能重复下单` 或触发用户级 `HTTP 429`（`5次/10s`）。
     - 100 张库存的秒杀券在 200 并发下最终 `tb_seckill_voucher.stock = 0`、`tb_voucher_order` 恰好新增 **100 条**订单，无超卖、无重复订单。
3. **接口与滑动窗口限流快速实测（PowerShell）**：
   ```powershell
   # 连续请求商铺详情接口 32 次，第 31 次起应返回 HTTP 429（IP 维度 30次/10s）
   1..32 | ForEach-Object {
     try {
       $r = Invoke-WebRequest "http://127.0.0.1:8080/api/shop/1" -UseBasicParsing
       "第 $_ 次: $($r.StatusCode)"
     } catch {
       "第 $_ 次: $($_.Exception.Response.StatusCode.value__)"
     }
   }
   ```

---

## 4. 探店笔记详情与点赞社交

**功能说明**
- 顶部支持探店实拍图浏览，下方展示作者头像、发布时间、「关注 / 已关注」按钮、完整探店图文与关联商铺卡片。
- 提供点赞互动与 **Top5 点赞用户头像墙**，底部固定快捷点赞与评论入口。

**核心技术实现**
- **点赞与排行榜**：使用 Redis `ZSet`（`blog:liked:{blogId}`）以点赞时间戳为 score，实现 O(1) 判断是否已点赞与按时间排序查询前 5 位点赞用户。
- **关注与推模式 Feed 流**：关注关系同步写入 Redis `Set`（`follows:{userId}`）支持 `SINTER` 求共同关注；发布新笔记时采用写扩散（推模式）将笔记 ID 推送至粉丝 `ZSet` 收件箱（`feed:{fanId}`），支持滚动分页。

<p align="center">
  <img src="screenshots/blog-detail.png" alt="探店笔记详情与点赞墙" width="340" />
</p>

---

## 5. LangGraph 智能客服与到店预约（多轮对话完整闭环）

**功能说明与完整交互流程**
以下两张连贯截图展示了一次完整的 **4 轮多工具协同对话 + Human-in-the-loop 到店预约落库闭环**：
1. **第 1 轮（RAG 平台规则问答）**：用户询问「秒杀券怎么用？有限购规则吗？」→ 智能体调用 `lookup_platform_help` 从内存向量库检索 `platform_faq.md` 并精准作答。
2. **第 2 轮（跨服务业务查询）**：用户询问「帮我查一下炭火牧场烤肉的营业时间和优惠券」→ 智能体调用 `search_shops` 与 `get_shop_vouchers`，通过 `httpx` 请求 Spring Boot 实时返回门店营业时间与在售优惠券库存。
3. **第 3 轮（预约起草与人工确认卡，左图）**：用户发起「帮我预约明晚7点去这家店」→ 智能体调用 `prepare_appointment` 核验时间与商铺后，在 Redis 写入有效期 15 分钟的预约草稿，前端底部弹出暖色 **「请核对到店预约信息」确认卡**。
4. **第 4 轮（确认提交落库 + 回查验证，右图）**：用户点击 **「确认提交预约」** 按钮 → 请求 `POST /api/assistant/appointments/confirm` 校验草稿并调用 Spring Boot 幂等写入 MySQL `tb_visit_appointment`（唯一键 `(user_id, request_id)`），确认卡收起并提示 `预约已登记，等待处理。预约编号 1024。`；随后追问「帮我查一下我的预约记录」，智能体调用 `get_my_appointments` 立即回查出刚刚落库的 `#1024` 预约记录。

| ① 多轮问答（RAG + 查店查券）与弹出预约确认卡 | ② 点击确认提交预约 + 回查 MySQL 预约记录 |
| :---: | :---: |
| <img src="screenshots/assistant-multiturn-draft.png" alt="智能客服多轮对话与预约确认卡" width="310" /> | <img src="screenshots/assistant-confirmed.png" alt="确认提交预约并回查预约记录" width="310" /> |

**核心技术实现**
- **独立 Python FastAPI + LangGraph 服务（`:8091`）**：由 Nginx `/api/assistant/*` 路由转发，构建 `StateGraph(MessagesState)` ReAct 循环（`START → model ⇄ tools`，`recursion_limit=9`）。
- **数据隔离与安全治理**：Python 服务不直连 MySQL，登录令牌仅透传给 Spring Boot 验权与读写业务数据；Redis 负责保存最近 8 轮对话历史（24h TTL）、预约草稿（15m TTL）、会话级并发锁（`409`）及提问限流（`12次/60s` → `429`）。

---

## 6. 手机号验证码登录与无状态鉴权

**功能说明**
- 支持手机号快捷获取短信验证码登录，新手机号自动完成注册，无需记忆密码；同时也支持切换密码登录。

**核心技术实现**
- **Redis 分布式会话**：验证码存入 Redis `String`（`login:code:{phone}`，2 分钟过期）；登录成功后生成随机 Token，以 `Hash` 结构保存脱敏用户信息至 `login:token:{token}`。
- **双拦截器链**：`RefreshTokenInterceptor`（`order=0`）全路径拦截刷新活跃用户 Token 有效期并存入 `ThreadLocal`；`LoginInterceptor`（`order=1`）对受保护接口统一校验登录态。

<p align="center">
  <img src="screenshots/login.png" alt="手机号验证码登录页" width="340" />
</p>
