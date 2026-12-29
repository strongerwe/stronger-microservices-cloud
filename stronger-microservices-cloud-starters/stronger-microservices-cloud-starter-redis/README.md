# Stronger Redis Starter

适用于 JDK 25、Spring Boot 3.5 的缓存与方法级分布式锁。应用继承 `io.stronger:stronger-microservices-cloud` 或导入 `io.stronger:stronger-microservices-cloud-dependencies` 后，只需声明以下依赖。框架版本为 `0.0.1-SNAPSHOT`，业务版本可独立设置。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-redis-spring-boot-starter</artifactId>
</dependency>
```

Starter 组装核心模块与自动配置。核心模块 `stronger-microservices-cloud-redis-core` 直接依赖 `org.redisson:redisson`，提供 `StrongerRedisService` 和带有 `@Aspect` 的 `RedissonLockAspect`。自动配置按条件注册这两个类，外部项目无需扫描框架包。仅继承 Parent 或导入 BOM 不会引入 Redis 客户端。

## 配置

```yaml
spring:
  data:
    redis:
      host: 127.0.0.1
      port: 6379
      database: 0
      connect-timeout: 2s
      timeout: 3s
stronger:
  redis:
    enabled: true
    key-prefix: "orders:"
    lock-enabled: true
```

| 属性 | 默认值 | 行为 |
| --- | --- | --- |
| `stronger.redis.enabled` | `true` | 关闭时停用本组件提供的服务、模板、序列化器、锁切面和客户端。Spring Boot 自身和业务声明的 Bean 仍生效。 |
| `stronger.redis.key-prefix` | 空字符串 | 原样拼接在顶层键和默认客户端的锁名之前。应用传入逻辑键，前缀中自行包含分隔符。Hash 字段不加前缀。 |
| `stronger.redis.lock-enabled` | `true` | 关闭后保留缓存服务，停用默认锁客户端与切面。关闭 Spring AOP 也会停用默认锁。 |

缓存复用 Spring Boot 的 `RedisConnectionFactory`，默认使用 Lettuce。存在多个连接工厂时需标明主候选。锁使用独立的 Redisson 3.51.0 客户端，按需初始化，随上下文关闭。两者通过 Boot 的 `RedisConnectionDetails` 共享单机、哨兵或集群连接信息。单独替换连接工厂时也应提供对应的连接信息或锁客户端。

## 使用和覆盖

注入 `StrongerRedisService`。字符串 `set/get` 按 UTF-8 原文读写，`setCacheObject` 和 Hash 值默认使用核心的 Fastjson2 序列化器。显式 `setJson/getJson` 沿用核心的 JSON 格式。缓存的有效期和失效后的读源策略由应用决定。

```java
redis.set("status:42", "paid", 5L, TimeUnit.MINUTES);
redis.setHash("order:42", "status", "paid");
String status = redis.getHash("order:42", "status");
```

### 读取业务对象

框架包外的 DTO 建议显式指定目标类型。旧的无类型 Hash 方法保留模板解码结果，直接赋给业务对象可能发生类型转换异常。下面的 `Order` 是业务类型，`TypeReference` 来自 `com.alibaba.fastjson2`。

```java
redis.setCacheObject("detail:42", order, 5L, TimeUnit.MINUTES);
Order detail = redis.getCacheObject("detail:42", Order.class);
redis.setHash("orders", "42", order);
Order item = redis.getHash("orders", "42", Order.class);
List<Order> items = redis.getHashValues("orders", List.of("42", "43", "42"), Order.class);
Map<String, Order> all = redis.getHashAll("orders", Order.class);
redis.setHash("pages", "1", List.of(order));
List<Order> page = redis.getHash("pages", "1", new TypeReference<List<Order>>() {});
```

这四种读取方法都接受 `Class<T>` 或 `TypeReference<T>`。Hash 的 T 描述单个字段。批量读取保留顺序、重复字段和缺失位置，缺失值返回 null。全量读取缺失的 Hash 得到空映射。转换失败会抛出异常。默认 JSON 编码不能直接读取历史裸文本字段，已有字符串 Hash 可通过 `strongerStringRedisTemplate` 的 Hash 操作读取，或使用业务序列化器。类型化读取不迁移或覆盖旧数据。

### 删除与有效期

```java
Boolean present = redis.hasHashKey("orders", "42");
Long removed = redis.deleteHash("orders", "42", "43");
Boolean deleted = redis.delete("detail:42");
```

`deleteHash` 只删除指定字段，空数组返回 0。剩余字段保留整键的过期时间。传入逻辑键，不重复拼接前缀。同步删除返回实际结果，管道或事务中可能先返回 null。

带时长的写入与 `expire` 要求时长至少为 1 毫秒，单位不能为空。无效时长或溢出会在发送命令前抛出 `IllegalArgumentException`。无过期需求时用不带时长的写入重载。

### 锁键与事务边界

给需要互斥的 Spring Bean 方法添加 `@RedissonLock(keyTemplate = "lock:order:{}", suffix = "#p0")`。通过 Spring 代理调用时，第一个参数为 `42` 会使用示例配置下的 `orders:lock:order:42`。同类内部直接调用不会经过代理。关闭切面后注解不再提供互斥保护。

- 固定键可用 `@RedissonLock(keyTemplate = "job:sync")`。动态模板只保留一个占位符，例如 `{}` 或 `{id}`。无后缀时 `{sync}` 等非空 Redis 哈希标签原样保留。
- `#p0`、`#a0`、`#arg0` 都表示首个参数。命名表达式 `#orderId` 需要业务应用编译时保留 `-parameters`，仅导入 BOM 不会设置编译选项。缺失变量、语法错误、空后缀值和模板不匹配会在获取锁前报错。
- 同一同步代理方法以默认顺序新开 Spring 事务时，先获取锁，再开始事务，提交或回滚完成后释放。若只加入调用方已有的事务，锁仍随本方法退出释放。需要保护整个外层事务时，把锁放到最外层代理入口，或让加锁方法调用另一个 Bean 的事务方法。
- 自定义事务顺序、异步返回和响应式调用需另行验证。固定租约要覆盖整个业务与提交过程。租约到期后业务可能仍在执行。仅释放锁失败时调用方会收到异常，此时业务可能已提交，避免盲目重试。

### 自定义 Bean

| 应用提供的 Bean | 框架行为 |
| --- | --- |
| 类型为 `StrongerRedisService`、`RedissonClient` 或 `RedissonLockAspect` | 对应默认实现退让。自定义锁客户端自行管理前缀与连接，自定义切面需标注 `@Aspect`。 |
| 名为 `strongerRedisKeySerializer` 的 `RedisSerializer<String>` | 替换两个专用模板的顶层键序列化，前缀由该实现处理。 |
| 名为 `strongerRedisValueSerializer` 的 `RedisSerializer<Object>` | 替换对象和 Hash 值的序列化，显式 JSON 方法仍使用 Fastjson2。 |
| `strongerRedisTemplate` 或 `strongerStringRedisTemplate` | 同名专用模板退让。直接使用框架模板时用 `@Qualifier` 指定名称。Boot 原生模板保持原配置。 |

例如，业务已有兼容序列化器时，可在应用配置中声明下面的 Bean。

```java
@Bean("strongerRedisValueSerializer")
RedisSerializer<Object> strongerRedisValueSerializer(
        @Qualifier("existingSerializer") final RedisSerializer<Object> serializer) {
    return serializer;
}
```

## 故障、升级和验证

- **升级检查**。将依赖 `expire(key, 0)` 的调用改为 `delete(key)`，核对动态锁参数和占位符。先确保所有实例生成相同的物理键，再滚动更新。回退时一并恢复业务代码、BOM 和组件版本，尤其注意旧版锁在事务提交前释放的风险。

- Redis 不可用时，启动无需预先建连，调用缓存会向上抛出连接异常。启用切面时，获取锁失败会抛出异常，受保护方法不会执行。
- 旧数据沿用原键前缀和编码。更换前缀或序列化器前先验证旧值可读。所有竞争同一资源的实例必须使用一致的锁键，避免滚动发布时使用不同前缀。回退时恢复原框架版本、键前缀及序列化器。
- 在仓库根目录运行 `mvn clean verify` 验证自动装配。针对独立的本机测试 Redis 运行 `mvn -Dstronger.redis.test.port=6379 clean verify`，额外覆盖实际读写、锁释放和连接失败。测试使用数据库 0 和 3。
