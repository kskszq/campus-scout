# 秒杀订单与 Kafka

秒杀接口在 Redis 中完成库存预扣、一人一单校验和待发送订单记录。后台发布器把订单发到 Kafka，收到 broker 确认后删除 Redis 中的待发送记录。Kafka 消费者在同一个 MySQL 事务里扣减库存和写入订单，事务成功返回后再提交消费位点。

Kafka 发送失败或应用在确认后、删除待发送记录前退出时，记录会再次发送。同一用户和优惠券使用相同的 Kafka 消息键。消费者先查已有订单，并通过 MySQL 的用户与券联合唯一键防止并发重复写入。

## 启动与升级

1. 启动 Kafka，然后配置应用实际使用的连接地址。默认地址为 `127.0.0.1:9092`。
2. 新环境使用初始化 SQL 建表。已有库先确认没有重复的用户券订单，再添加下方的唯一索引。请在切换前核对旧 Redis Stream 中的未完成订单与 MySQL 订单，处理差异后再接收新请求。
3. 启动 Spring Boot。应用会尝试创建三分区订单主题。应用账号没有建主题权限时，先由 Kafka 管理员建好主题。

```sql
ALTER TABLE tb_voucher_order
    ADD UNIQUE KEY uk_voucher_order_user_voucher (user_id, voucher_id);
```

| 环境变量 | 默认值 |
| --- | --- |
| `CAMPUS_SCOUT_KAFKA_BOOTSTRAP_SERVERS` | `127.0.0.1:9092` |
| `CAMPUS_SCOUT_KAFKA_ORDER_TOPIC` | `campus.seckill.orders` |
| `CAMPUS_SCOUT_KAFKA_ORDER_GROUP` | `campus-seckill-orders` |
| `CAMPUS_SCOUT_KAFKA_ORDER_REPLICAS` | `1` |

## 失败处理边界

- 接口返回订单 ID 表示预扣成功、订单已受理。最终订单以 MySQL 写入结果为准。
- 消费失败会重试。库存长期不一致或消息内容有误时，该分区可能暂停处理后续订单，需要核对库存和订单。
- 待发送记录依赖 Redis 的持久化。Kafka 的副本数默认按单节点演示配置，实际可靠性取决于 Redis 持久化与 Kafka 的副本、同步副本设置。
