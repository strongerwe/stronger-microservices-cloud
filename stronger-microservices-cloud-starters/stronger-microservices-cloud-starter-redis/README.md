# Redis Starter 接入指南

Redis Starter 提供字符串、JSON 和 Hash 缓存读写，以及基于 Redisson 的方法级分布式锁。以下示例按订单号加锁，并将订单状态缓存 5 分钟。

[运行 Redis 示例](../../docking-example/README.md#redis) · [查看缓存与加锁代码](../../docking-example/redis-starter-example/src/main/java/example/redis/OrderCache.java)

## 1. 接入应用

当前工程使用 JDK 25、Spring Boot 3.5.11 和框架版本 `0.0.1-SNAPSHOT`。从源码接入时，在仓库根目录执行 `mvn clean install`。业务项目可以继承 `io.stronger:stronger-microservices-cloud`，也可以保留自己的 Parent，导入以下 BOM。

```xml
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>io.stronger</groupId>
            <artifactId>stronger-microservices-cloud-dependencies</artifactId>
            <version>0.0.1-SNAPSHOT</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

两种方式都在应用的 `dependencies` 中添加以下依赖，业务版本可独立设置。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-redis-spring-boot-starter</artifactId>
</dependency>
```

Starter 组装核心模块与自动配置。核心模块 `stronger-microservices-cloud-redis-core` 直接依赖 `org.redisson:redisson`，提供 `StrongerRedisService` 和带有 `@Aspect` 的 `RedissonLockAspect`。自动配置按条件注册这两个类，外部项目无需扫描框架包。仅继承 Parent 或导入 BOM 不会引入 Redis 客户端。

## 2. 配置 Redis

在应用的 `application.yml` 中配置 Redis 连接和键前缀。以下示例使用本机 Redis。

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

## 3. 读写缓存并使用分布式锁

将下面的 `OrderStatusCache.java` 放入业务应用能扫描到的包中，并按实际情况调整包名。示例按订单号对写操作加锁，状态缓存保留 5 分钟。

```java
package com.example.orders;

import io.stronger.redis.StrongerRedisService;
import io.stronger.redis.annotation.RedissonLock;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * 订单状态缓存服务
 *
 * <p>类型：class；源文件：OrderStatusCache.java</p>
 * <p>创建时间：2026/12/27 21:25</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@Service
public class OrderStatusCache {

    private final StrongerRedisService redis;

    public OrderStatusCache(final StrongerRedisService redis) {
        this.redis = redis;
    }

    @RedissonLock(keyTemplate = "lock:order:{}", suffix = "#p0")
    public void update(final String orderId, final String status) {
        redis.set("status:" + orderId, status, 5L, TimeUnit.MINUTES);
    }

    public String find(final String orderId) {
        return redis.get("status:" + orderId);
    }
}
```

在另一个 Spring Bean 中注入 `OrderStatusCache`，调用 `update("42", "paid")` 后，`find("42")` 应返回 `paid`。按上述配置，Redis 中的缓存键为 `orders:status:42`。注解中的 `#p0` 取第一个参数，生成锁键 `orders:lock:order:42`，方法结束后释放锁。

## 4. 常用缓存操作

以下示例中的 `redis` 是注入的 `StrongerRedisService`。字符串 `set/get` 按 UTF-8 原文读写，`setCacheObject` 和 Hash 值默认使用框架的 Fastjson2 序列化器。`setJson/getJson` 显式使用 Fastjson2，独立于模板的值序列化器。

| 场景 | 写入示例 | 读取示例 |
| --- | --- | --- |
| 字符串 | `redis.set("status:42", "paid", 5L, TimeUnit.MINUTES)` | `redis.get("status:42")` |
| JSON 对象 | `redis.setJson("detail:42", order, Duration.ofMinutes(5))` | `redis.getJson("detail:42", Order.class)` |
| 模板对象 | `redis.setCacheObject("item:42", order)` | `redis.getCacheObject("item:42", Order.class)` |
| Hash 对象 | `redis.setHash("items", "42", order)` | `redis.getHash("items", "42", Order.class)` |
| Hash 字段 | `redis.setHash("order:42", "status", "paid")` | `String status = redis.getHash("order:42", "status")` |
| 键过期时间 | `redis.expire("order:42", 300)` | `redis.getExpire("order:42")` |

示例中的 `Order` 是业务对象类型，`Duration` 来自 `java.time`。Hash 的过期时间作用于整个键。使用默认前缀处理时，调用方只传入逻辑键，避免重复拼接 `orders:`。

### 读取业务对象

读取 DTO 时建议显式指定目标类型。未指定类型的 Hash 读取方法直接返回模板解码结果，赋给业务对象时可能发生类型转换异常。下面的 `TypeReference` 来自 `com.alibaba.fastjson2`。

```java
redis.setHash("items", "42", order);
List<Order> items = redis.getHashValues("items", List.of("42", "43", "42"), Order.class);
Map<String, Order> all = redis.getHashAll("items", Order.class);
redis.setHash("pages", "1", List.of(order));
List<Order> page = redis.getHash("pages", "1", new TypeReference<List<Order>>() {});
```

`getCacheObject`、`getHash`、`getHashValues` 和 `getHashAll` 都接受 `Class<T>` 或 `TypeReference<T>`。Hash 的 `T` 描述单个字段值。批量读取保留顺序、重复字段和缺失位置，缺失值返回 `null`。全量读取缺失的 Hash 得到空映射。转换失败会抛出异常。对按纯文本写入的 Hash，可使用 `strongerStringRedisTemplate` 的 Hash 操作读取，或提供对应的值序列化器。

### 删除与有效期

```java
Boolean present = redis.hasHashKey("items", "42");
Long removed = redis.deleteHash("items", "42", "43");
Boolean deleted = redis.delete("detail:42");
```

`deleteHash` 只删除指定字段，空数组返回 0。剩余字段保留整键的过期时间。传入逻辑键，不重复拼接前缀。同步删除返回实际结果，管道或事务中可能先返回 null。

带时长的写入与 `expire` 要求时长至少为 1 毫秒，单位不能为空。无效时长或溢出会在发送命令前抛出 `IllegalArgumentException`。无过期需求时用不带时长的写入重载。

## 5. 锁键与事务边界

给需要互斥的 Spring Bean 方法添加 `@RedissonLock(keyTemplate = "lock:order:{}", suffix = "#p0")`。通过 Spring 代理调用时，第一个参数为 `42` 会使用示例配置下的 `orders:lock:order:42`。同类内部直接调用不会经过代理。关闭切面后注解不再提供互斥保护。

- 固定键可用 `@RedissonLock(keyTemplate = "job:sync")`。动态模板只保留一个占位符，例如 `{}` 或 `{id}`。无后缀时 `{sync}` 等非空 Redis 哈希标签原样保留。
- `#p0`、`#a0`、`#arg0` 都表示首个参数。命名表达式 `#orderId` 需要业务应用编译时保留 `-parameters`，仅导入 BOM 不会设置编译选项。缺失变量、语法错误、空后缀值和模板不匹配会在获取锁前报错。
- 同一同步代理方法以默认顺序新开 Spring 事务时，先获取锁，再开始事务，提交或回滚完成后释放。若只加入调用方已有的事务，锁仍随本方法退出释放。需要保护整个外层事务时，把锁放到最外层代理入口，或让加锁方法调用另一个 Bean 的事务方法。
- 自定义事务顺序、异步返回和响应式调用需另行验证。固定租约要覆盖整个业务与提交过程。租约到期后业务可能仍在执行。仅释放锁失败时调用方会收到异常，此时业务可能已提交，避免盲目重试。

## 6. 自定义 Bean

| 应用提供的 Bean | 框架行为 |
| --- | --- |
| 类型为 `StrongerRedisService`、`RedissonClient` 或 `RedissonLockAspect` | 对应默认实现退让。自定义锁客户端自行管理前缀与连接，自定义切面需标注 `@Aspect`。 |
| 名为 `strongerRedisKeySerializer` 的 `RedisSerializer<String>` | 替换两个专用模板的顶层键序列化，前缀由该实现处理。 |
| 名为 `strongerRedisValueSerializer` 的 `RedisSerializer<Object>` | 替换对象和 Hash 值的序列化，显式 JSON 方法仍使用 Fastjson2。 |
| `strongerRedisTemplate` 或 `strongerStringRedisTemplate` | 同名专用模板退让。直接使用框架模板时用 `@Qualifier` 指定名称。Boot 原生模板保持原配置。 |

要复用应用自己的序列化器，可在应用配置中声明下面的 Bean。

```java
@Bean("strongerRedisValueSerializer")
RedisSerializer<Object> strongerRedisValueSerializer(
        @Qualifier("existingSerializer") final RedisSerializer<Object> serializer) {
    return serializer;
}
```

## 7. 故障与验证

- Redis 不可用时，启动无需预先建连，调用缓存会向上抛出连接异常。启用切面时，获取锁失败会抛出异常，受保护方法不会执行。
- 所有竞争同一资源的实例必须使用一致的锁键，包括前缀。更换前缀或序列化器会影响缓存的定位和读取。

在框架仓库根目录执行 `mvn -pl :stronger-microservices-cloud-redis-spring-boot-starter -am clean verify` 验证自动装配。未指定测试端口时，依赖真实 Redis 的用例会跳过。

如需验证实际读写、锁释放和连接失败，请使用独立的本机测试 Redis。测试会读写数据库 0 和 3，请将下面的端口替换为测试实例端口。

```sh
mvn -pl :stronger-microservices-cloud-redis-spring-boot-starter -am -Dstronger.redis.test.port=6379 clean verify
```
