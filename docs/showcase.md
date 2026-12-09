# 校园优选 · 功能效果与界面展示

本文档整理了 **校园优选（Campus Scout）** 核心业务页面的实际运行界面截图与对应的后端工程实现，方便在不搭建本地环境（MySQL / Redis / Kafka / Nginx / Python）的情况下快速了解项目全貌。

> [← 返回项目首页 README](../README.md) · [查看系统架构图](architecture.svg)

## 目录

1. [首页总览与校园热榜](#1-首页总览与校园热榜)
2. [商铺列表与 GEO 附近好店](#2-商铺列表与-geo-附近好店)
3. [商铺详情与限时秒杀代金券](#3-商铺详情与限时秒杀代金券)
4. [探店笔记详情与点赞社交](#4-探店笔记详情与点赞社交)
5. [LangGraph 智能客服与到店预约](#5-langgraph-智能客服与到店预约)
6. [手机号验证码登录与无状态鉴权](#6-手机号验证码登录与无状态鉴权)

---

## 1. 首页总览与校园热榜

**功能说明**
- 顶部提供城市切换、关键词搜索框、热门搜索快捷标签以及直达 **AI 智能客服** 与 **个人中心** 的入口。
- 中部为 10 大校园生活服务分类金刚区（现代渐变矢量图标）与「限时秒杀好券 / AI 选店与预约」双卡频道。
- 下方为双列瀑布流「达人探店精选」，支持按 `全部 / 美食 / 咖啡甜品 / 夜宵` 筛选、点赞互动与滚动加载。

**核心技术实现**
- 商铺分类接口 `GET /api/shop-type/list` 与热门探店流 `GET /api/blog/hot` 由 Spring Boot 提供，配合 Redis 缓存与分页查询。
- 探店卡片上的点赞状态实时查询 Redis `ZSet`（`blog:liked:{blogId}`）。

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
- **IP 维度滑动窗口限流**：商铺查询接口（`/shop/{id}`、`/shop/of/type`、`/shop/of/name`）挂载 `@RateLimiter(type = IP, window = 10, limit = 30)`，经由 Nginx 注入可信 `X-Forwarded-For` + `limiter.lua` 原子防刷。

<p align="center">
  <img src="screenshots/shop-list.png" alt="商铺列表与附近好店" width="340" />
</p>

---

## 3. 商铺详情与限时秒杀代金券

**功能说明**
- 顶部展示店铺评分、口味/环境/服务细分指标、区域好评榜徽章、多图画廊、营业时间与门店地址。
- 中部为优惠券与限时秒杀专区，同时支持普通代金券与 **限时限量秒杀券**（展示折扣、剩余库存、开抢时间段及一键「限时抢购」按钮）。
- 下方为网友评价标签与图文评论列表。

**核心技术实现**
- **商铺缓存治理**：通过 `CacheClient` 统一封装缓存空值防穿透、互斥锁与逻辑过期防击穿，更新商铺时采用「先更 DB、再删缓存」策略。
- **高并发秒杀全链路（Redis Outbox + Kafka）**：
  1. 入口叠加全局（`100次/1s`）与用户（`5次/10s`）双维度滑动窗口限流。
  2. `seckill.lua` 在 Redis 内原子完成库存预扣（`seckill:stock:*`）、一人一单校验（`seckill:order:*`）与待发送事件登记（`seckill:kafka:outbox`）。
  3. 后台 `VoucherOrderOutboxPublisher` 定时同步投递至 3 分区 Kafka 主题（`acks=all` + 幂等生产者），消费者在单 MySQL 事务内查重、乐观锁扣减库存（`stock > 0`）并配合联合唯一索引 `uk(user_id, voucher_id)` 幂等落库。

<p align="center">
  <img src="screenshots/shop-detail-seckill.png" alt="商铺详情与限时秒杀代金券" width="340" />
</p>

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

## 5. LangGraph 智能客服与到店预约

**功能说明**
- 用户可通过自然语言询问平台规则、周边商家、在售优惠券、个人已购券单，或直接发起到店预约。
- 涉及写入数据库的到店预约操作采用 **Human-in-the-loop 二次确认机制**：AI 助手先校验时间与商铺信息并生成底部「请核对到店预约信息」确认卡，用户核对无误点击 **「确认提交预约」** 后才正式入库。

**核心技术实现**
- **独立 Python FastAPI + LangGraph 服务（`:8091`）**：由 Nginx `/api/assistant/*` 路由转发，启动 `StateGraph` ReAct 工具调用循环（`START → model ⇄ tools`）。
- **RAG 与跨服务工具调用**：使用进程内 `InMemoryVectorStore` 检索平台 FAQ；商家/优惠券/预约数据全部通过 `httpx` 携带用户登录 Token 回调 Spring Boot HTTP 接口，Python 服务不直连 MySQL。
- **Redis 会话治理**：持久化最近 8 轮对话历史（24h TTL）、预约草稿（15m TTL）、会话级分布式锁（防并发 `409`）及用户提问限流（`12次/60s` → `429`）；预约表 `tb_visit_appointment` 通过 `(user_id, request_id)` 唯一键实现幂等防重。

<p align="center">
  <img src="screenshots/assistant-chat.png" alt="LangGraph 智能客服与到店预约确认卡" width="340" />
</p>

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
