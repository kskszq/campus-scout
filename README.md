# 校园优选 · Campus Scout

校园优选是一个面向校园周边生活服务的点评项目。用户可以查找商铺、浏览和发布探店笔记、关注其他用户、参与优惠券秒杀。项目基于 Redis 实战课程示例整理，重点展示 Redis 在登录、缓存、地理位置查询和异步下单中的用法。


## 系统架构

![系统架构图](docs/architecture.svg)

## 界面预览

<p align="center">
  <img src="docs/home-preview.png" alt="校园优选主页预览" width="380" />
</p>

> 更多核心功能实际运行效果（商铺列表与 GEO、限时秒杀代金券、探店详情与点赞墙、LangGraph 智能客服与到店预约、验证码登录页），请查看完整图文说明：**[功能效果与界面展示（docs/showcase.md）](docs/showcase.md)**。

## 功能一览

| 模块 | 功能 |
| --- | --- |
| 用户 | 手机号验证码登录、查看个人资料、按天签到、查询当月连续签到天数 |
| 商铺 | 按分类或名称查找商铺，查看详情，传入经纬度时查询附近商铺 |
| 探店笔记 | 发布图文笔记、浏览热门内容、点赞和查看点赞用户 |
| 社交 | 关注与取消关注、查看共同关注、滚动加载关注动态 |
| 优惠券 | 查看商铺优惠券、创建秒杀券、抢券后异步写入订单 |

## 技术栈与结构

| 层级 | 技术 |
| --- | --- |
| 前端 | HTML、CSS、Vue 2、Element UI、Axios |
| 后端 | Java 8、Spring Boot 2.3、MyBatis-Plus、Maven |
| 数据与并发 | MySQL、Redis、Lettuce、Kafka |
| 本地网关 | Nginx 提供静态页面，将 `/api/` 请求转发给后端 |

```mermaid
flowchart LR
    Browser["浏览器"] --> Nginx["Nginx :8080"]
    Nginx -->|API 请求| Backend["Spring Boot :8081"]
    Backend --> Mysql["MySQL"]
    Backend --> Redis["Redis"]
    Backend --> Kafka["Kafka"]
```

MySQL 保存商铺、用户、笔记、关注关系和订单。Redis 保存验证码、登录态、缓存和业务索引。Kafka 在后台发布器和订单消费者之间传递秒杀消息。

## Redis 用在了哪些地方

| 场景 | 数据结构或机制 | 当前实现 |
| --- | --- | --- |
| 验证码与登录态 | String、Hash | 用 `login:code:{phone}` 保存验证码，用 `login:token:{token}` 保存用户信息。请求拦截器读取登录态并续期。 |
| 商铺详情缓存 | String | 先读缓存，未命中时查 MySQL。对不存在的店铺短暂缓存空值，减少重复查库。商铺更新后删除对应缓存。 |
| 附近商铺 | GEO | 按商铺类别建立位置索引，先用 Redis 查询附近店铺 ID 和距离，再查 MySQL 获取详情。 |
| 点赞和关注动态 | ZSet | 用时间戳给点赞和动态排序，查询关注动态时用时间戳和偏移量滚动分页。 |
| 共同关注 | Set | 对两位用户的关注集合求交集，再查询对应用户资料。 |
| 用户签到 | Bitmap | 每个用户每月一张位图，每天对应一位，从当天向前统计连续签到天数。 |
| 秒杀下单 | Lua、Set、ZSet、Kafka | Lua 校验库存和重复购买、预扣 Redis 库存并登记待发送事件。Kafka 消费者在一个 MySQL 事务中扣库存、写订单。 |

商铺详情当前启用的是缓存空值方案。`CacheClient` 中还保留了互斥锁和逻辑过期两种缓存重建实现。

### 秒杀请求如何处理

1. 创建秒杀券时，后端把活动信息写入数据库，并初始化 Redis 库存。
2. 用户提交抢券请求后，`seckill.lua` 检查库存和购买记录。条件满足时，脚本扣减 Redis 库存、记录购买用户，再登记待发送的 Kafka 订单事件。
3. 接口返回已受理的订单 ID。发布器收到 Kafka 确认后移除待发送事件，消费者再检查已有订单并在同一事务中完成扣库存和保存订单。

### 滑动窗口限流

秒杀入口叠加全局与用户额度，商铺查询按 IP 控制请求频率。限流在业务执行前完成，超额时返回 HTTP 429。额度、接入方式和验证步骤见 [滑动窗口限流](docs/sliding-window-rate-limit.md)。

## 目录导览

| 路径 | 内容 |
| --- | --- |
| [frontend/](frontend/) | 首页、登录、店铺详情、探店笔记页面以及静态资源 |
| [frontend/nginx.conf](frontend/nginx.conf) | 前端静态服务、API 转发和上传图片映射 |
| [src/main/java/com/campusscout/controller/](src/main/java/com/campusscout/controller/) | 用户、商铺、笔记和优惠券的 HTTP 接口 |
| [src/main/java/com/campusscout/service/impl/](src/main/java/com/campusscout/service/impl/) | 登录、缓存、关注、签到和下单逻辑 |
| [src/main/java/com/campusscout/utils/](src/main/java/com/campusscout/utils/) | 缓存工具、Redis 键名、订单 ID 生成和请求拦截器 |
| [src/main/resources/](src/main/resources/) | Spring Boot 配置、数据库初始化 SQL 和 Redis Lua 脚本 |
| [src/test/java/com/campusscout/](src/test/java/com/campusscout/) | GEO 数据导入、ID 生成、缓存与 HyperLogLog 演示 |

## 本地运行

准备 JDK 8、Maven、MySQL、Redis 6.2 或更新版本、Kafka 和 Nginx。以下命令在 Windows PowerShell 中运行，从仓库根目录开始。

### 1. 初始化 MySQL

新建本地演示数据库 `campus_scout`。初始化脚本会重建同名表，请使用专用的演示库。

```powershell
mysql -u root -p -e "CREATE DATABASE campus_scout CHARACTER SET utf8mb4;"
mysql --default-character-set=utf8mb4 -u root -p -D campus_scout -e "source src/main/resources/db/campus_scout.sql"
```

### 2. 启动 Redis 和 Kafka

启动 Redis 和 Kafka，Kafka 默认监听 `127.0.0.1:9092`。主题配置、已有数据库的唯一索引和旧订单切换步骤见 [秒杀订单与 Kafka](docs/seckill-kafka.md)。

### 3. 启动后端

根据本地配置设置下列环境变量。如果 MySQL 设置了密码，在启动前设置 `CAMPUS_SCOUT_DB_PASSWORD`。后端默认监听端口 `8081`。

| 环境变量 | 默认值 |
| --- | --- |
| `CAMPUS_SCOUT_DB_URL` | 本机 MySQL `3306` 端口的 `campus_scout` 数据库 |
| `CAMPUS_SCOUT_DB_USERNAME` | `root` |
| `CAMPUS_SCOUT_DB_PASSWORD` | 空 |
| `CAMPUS_SCOUT_REDIS_HOST` | `127.0.0.1` |
| `CAMPUS_SCOUT_REDIS_PORT` | `6379` |
| `CAMPUS_SCOUT_REDIS_PASSWORD` | 空 |
| `CAMPUS_SCOUT_IMAGE_UPLOAD_DIR` | 仓库根目录下的 `./imgs` |

```powershell
mvn spring-boot:run
```

已有数据库可以通过 `CAMPUS_SCOUT_DB_URL` 指定实际库名，继续使用原有数据。

### 4. 启动前端

保持后端运行，另开一个终端。若 `nginx` 未加入 PATH，用本机的 Nginx 可执行文件路径替换命令中的 `nginx`。

```powershell
New-Item -ItemType Directory -Force logs | Out-Null
$nginxPrefix = (Get-Location).Path.Replace('\', '/') + '/'
nginx -p $nginxPrefix -c frontend/nginx.conf
```

打开 [校园优选首页](http://127.0.0.1:8080/)。可先访问 [商铺分类接口](http://127.0.0.1:8080/api/shop-type/list)，确认页面、Nginx 转发和数据库查询能连通。登录时从后端 DEBUG 日志读取演示验证码。

## 智能客服

首页的「智能客服」支持查商家、查商家优惠券、查我的优惠券订单、申请到店预约和查我的预约。现有 Spring Boot 服务校验登录并读写业务数据。Python 服务用 LangChain 定义工具和检索平台帮助，用 LangGraph 调度模型与工具，并把最近八轮对话保存在 Redis 中，24 小时未使用后过期。

- 商家、订单和预约由业务接口提供实时数据。RAG 只检索 [平台常见问题](assistant_service/platform_faq.md)，向量索引存放于客服服务内存。
- 个人查询基于当前登录账号。预约先生成有效期 15 分钟的确认卡，再由用户点击提交。MySQL 记录状态为「待处理」，同一预约请求重试会返回已有记录。
- 大模型会收到问题、对话上下文和回答所需的业务工具结果。登录令牌只发给 Spring Boot。

启动前按上节运行 Spring Boot、Redis、MySQL 和 Nginx，再在现有数据库导入新增表。以下命令使用 PowerShell 7 和 Python 3.11 或更新版本：

```powershell
mysql --default-character-set=utf8mb4 -u root -p -D campus_scout -e "source src/main/resources/db/assistant_appointments.sql"
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r assistant_service/requirements.txt

$env:CAMPUS_ASSISTANT_BASE_URL = "https://<工作空间域名>/compatible-mode/v1"
$env:CAMPUS_ASSISTANT_API_KEY = Read-Host "模型服务 API Key" -MaskInput
.\.venv\Scripts\python.exe -m uvicorn assistant_service.app:app --host 127.0.0.1 --port 8091
```

| 环境变量 | 用途或默认值 |
| --- | --- |
| `CAMPUS_ASSISTANT_BASE_URL` | 必填，支持工具调用和文本嵌入的 OpenAI 兼容接口地址，可使用 [阿里云百炼的工作空间地址](https://www.alibabacloud.com/help/en/model-studio/compatibility-of-openai-with-dashscope) |
| `CAMPUS_ASSISTANT_API_KEY` | 必填，模型服务密钥 |
| `CAMPUS_ASSISTANT_MODEL` | 对话模型，默认 `qwen-plus` |
| `CAMPUS_ASSISTANT_EMBEDDING_MODEL` | 文本嵌入模型，默认 `text-embedding-v4` |
| `CAMPUS_ASSISTANT_REDIS_URL` | 默认 `redis://127.0.0.1:6379/0`，Redis 启用密码时在此设置连接 URL |
| `CAMPUS_ASSISTANT_JAVA_URL` | 默认 `http://127.0.0.1:8081` |

Nginx 将 `/api/assistant/` 转发到 `8091`。若 Nginx 已在运行，重新加载配置后，登录并打开 [智能客服页](http://127.0.0.1:8080/assistant.html)。可以先问一个商家的营业时间，再查询该店的优惠券，最后试填预约时间并检查确认卡。

客服服务使用 [LangChain 工具](https://docs.langchain.com/oss/python/langchain/tools)和 [LangGraph 状态图](https://docs.langchain.com/oss/python/langgraph/graph-api)。

## 主要接口

下表是后端路径。从 Nginx 访问时，路径前加 `/api`。

| 用途 | 方法与路径 |
| --- | --- |
| 获取验证码、登录 | `POST /user/code?phone={phone}`、`POST /user/login` |
| 商铺分类、详情、同类商铺 | `GET /shop-type/list`、`GET /shop/{id}`、`GET /shop/of/type` |
| 发布笔记、点赞、关注动态 | `POST /blog`、`PUT /blog/like/{id}`、`GET /blog/of/follow` |
| 共同关注 | `GET /follow/common/{id}` |
| 签到、连续签到统计 | `POST /user/sign`、`GET /user/sign/count` |
| 查看商铺优惠券、秒杀下单 | `GET /voucher/list/{shopId}`、`POST /voucher-order/seckill/{id}` |

## 演示范围

- 附近商铺依赖 Redis GEO 索引。导入演示库后，可运行 `mvn "-Dtest=CampusScoutApplicationTests#loadShopData" test` 写入索引。
- 验证码通过后端日志演示。登出接口待实现，HyperLogLog UV 统计保留在测试中。
- 秒杀接口返回订单 ID 时，后台落库可能仍在进行。Kafka 消息可重投递，消费者用已有订单和数据库唯一键处理重复请求。
