# 校园优选

用于练习 Redis 在校园生活服务与点评场景中的应用。代码基于 Redis 实战课程示例整理。

| 目录 | 内容 |
| --- | --- |
| `src/main/java` | Spring Boot 后端，包含登录、商铺缓存、优惠券秒杀、签到和探店笔记 |
| `src/main/resources/db/hmdp.sql` | MySQL 表结构和演示数据 |
| `frontend/` | HTML、Vue、Axios、样式、图片和 Nginx 配置 |

## 本地运行

1. 安装 JDK 8、Maven、MySQL、Redis 6.2 或更新版本，以及 Nginx。
2. 创建 `hmdp` 数据库并导入 `src/main/resources/db/hmdp.sql`。在应用使用的 Redis 数据库中执行 `XGROUP CREATE stream.orders g1 0 MKSTREAM` 初始化秒杀订单消费组。
3. 按需要设置下表中的环境变量，在仓库根目录运行 `mvn spring-boot:run`。后端默认监听 `8081`。
4. 在仓库根目录创建 `logs` 目录，以仓库根目录为 Nginx 的 `-p` 前缀，使用 `-c frontend/nginx.conf` 启动。浏览器访问 [本地页面](http://127.0.0.1:8080)。配置转发 `/api/` 请求，默认从仓库根目录的 `imgs/` 读取新上传的图片。

| 环境变量 | 默认值 |
| --- | --- |
| `HMDP_DB_URL` | 本机 MySQL 的 `hmdp` 数据库 |
| `HMDP_DB_USERNAME` | `root` |
| `HMDP_DB_PASSWORD` | 空 |
| `HMDP_REDIS_HOST` | `127.0.0.1` |
| `HMDP_REDIS_PORT` | `6379` |
| `HMDP_REDIS_PASSWORD` | 空 |
| `HMDP_IMAGE_UPLOAD_DIR` | `./imgs` |
