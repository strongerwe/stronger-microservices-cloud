# stronger-microservices-cloud

项目目前处于规划阶段。我们从过往微服务项目中梳理可复用的功能，结合源码分析和实验复盘技术选型，逐步构建新的微服务基础框架。

- [Agent 操作快捷指令](docs/Stronger-Agent操作快捷指令.md) 提供历史功能盘点、组件规划、工程验证和学习复盘的对话示例。
- [OpenSpec 协作指南](docs/history/openspec.md) 介绍如何提出变更、确认设计、验证并归档。
- [历史项目工具复盘](docs/history/README.md) 对照四个框架的工具和接入成本，[开发范围与阶段计划](docs/history/new.md) 列出 Stronger 的优先级、验收场景与暂缓项。

## Log Starter 接入指南

Servlet 应用继承 Stronger Parent 或导入框架 BOM 后，在 `dependencies` 中添加日志 Starter。业务无需配置数据库、Redis 或操作日志服务。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-log-spring-boot-starter</artifactId>
</dependency>
```

在经过 Spring 代理调用的公开方法上添加 `@AopLog(title = "提交订单", excludeParamNames = {"mobile", "token"})`。默认在 `logs/<应用名>.log` 中按同一个调用标识查找请求、响应和耗时。设置 `stronger.log.enabled=false` 可以关闭默认采集。

从原日志模块升级时需要替换依赖，覆写过 `saveOperLog` 的子类还需改用 `OperationLogEvent` 并重新编译。详见 [Log Starter 接入、过滤与迁移说明](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-log/README.md)。

## Redis Starter 接入指南

Redis Starter 提供字符串、JSON 和 Hash 缓存读写，以及基于 Redisson 的方法级分布式锁。应用引入一个依赖即可注入 `StrongerRedisService`，无需手动扫描框架包。

### 1. 引入 Maven 依赖

当前框架版本为 `0.0.1-SNAPSHOT`，使用 JDK 25 和 Spring Boot 3.5.11。首次从源码接入时，在框架仓库根目录执行 `mvn clean install`，将构件安装到本地 Maven 仓库。

在业务项目的 `pom.xml` 中导入框架 BOM 并添加 Starter。若已继承 `io.stronger:stronger-microservices-cloud` 或已导入该 BOM，只需添加下面的 Starter 依赖。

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

<dependencies>
    <dependency>
        <groupId>io.stronger</groupId>
        <artifactId>stronger-microservices-cloud-redis-spring-boot-starter</artifactId>
    </dependency>
</dependencies>
```

### 2. 配置 Redis

在业务项目的 `application.yml` 中配置连接和键前缀。缓存默认使用 Lettuce，分布式锁使用按需初始化的 Redisson 客户端，两者共用 Spring Boot 的 Redis 连接信息。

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

| 配置项 | 默认值 | 作用 |
| --- | --- | --- |
| `stronger.redis.enabled` | `true` | 控制框架的 Redis 自动装配。关闭后，Spring Boot 原生配置和业务自定义 Bean 仍可生效。 |
| `stronger.redis.key-prefix` | 空字符串 | 自动拼接到缓存键和默认锁名之前。分隔符由应用指定，Hash 字段名保持原样。 |
| `stronger.redis.lock-enabled` | `true` | 控制默认锁客户端和切面。仅使用缓存时可设为 `false`。 |

### 3. 读写缓存并使用分布式锁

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

**分布式锁依赖 Spring AOP 代理。** 同类内部直接调用、关闭 AOP 或停用默认锁切面时，注解无法提供默认的互斥保护。启用切面时，获取锁失败会抛出异常，方法体不会执行。

### 4. 常用操作

| 场景 | 写入示例 | 读取示例 |
| --- | --- | --- |
| 字符串 | `redis.set("status:42", "paid", 5L, TimeUnit.MINUTES)` | `redis.get("status:42")` |
| JSON 对象 | `redis.setJson("detail:42", order, Duration.ofMinutes(5))` | `redis.getJson("detail:42", Order.class)` |
| 模板对象 | `redis.setCacheObject("item:42", order)` | `redis.getCacheObject("item:42", Order.class)` |
| Hash 对象 | `redis.setHash("items", "42", order)` | `redis.getHash("items", "42", Order.class)` |
| Hash 字段 | `redis.setHash("order:42", "status", "paid")` | `String status = redis.getHash("order:42", "status")` |
| 键过期时间 | `redis.expire("order:42", 300)` | `redis.getExpire("order:42")` |

示例中的 `Order` 是业务对象类型，`Duration` 来自 `java.time`。Hash 的过期时间作用于整个键。使用默认前缀处理时，调用方只传入逻辑键，避免重复拼接 `orders:`。

升级时注意，带时长的写入和续期至少需要 1 毫秒，删除请用 `delete(key)` 或 `deleteHash(key, fields...)`。动态锁键参数缺失时直接报错。同一方法新开的默认事务会在持锁期间提交或回滚，已有外层事务仍由调用方管理。

有关自定义模板、替换序列化器、覆盖默认 Bean 和运行集成测试的说明，见 [Redis Starter 详细文档](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-redis/README.md)。
