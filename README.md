# stronger-microservices-cloud

Stronger 是基于 JDK 25 和 Spring Boot 3.5.11 的 Java 微服务基础框架。核心模块提供统一响应、业务异常和基础实体。应用可按需引入 Starter，记录方法调用日志、读写 Redis 缓存或使用分布式锁。

从源码接入时，在仓库根目录执行 `mvn clean install`。业务项目继承 [Stronger Parent](pom.xml) 或导入[框架 BOM](stronger-microservices-cloud-dependencies/pom.xml) 后，在 `dependencies` 中添加所需的 Starter。

## Log Starter 接入指南

Log Starter 记录方法入参、响应、耗时和异常类型。Servlet 应用无需配置数据库、Redis 或远程日志服务。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-log-spring-boot-starter</artifactId>
</dependency>
```

在经过 Spring 代理调用的公开方法上添加 `@AopLog(title = "提交订单", excludeParamNames = {"mobile", "token"})`。默认在 `logs/<应用名>.log` 中按同一个调用标识查找请求、响应和耗时。设置 `stronger.log.enabled=false` 可以关闭默认采集。

Map 和嵌套 DTO 的字段排除示例、日志文件配置及自定义切面用法，见 [Log Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-log/README.md)。

## Redis Starter 接入指南

Redis Starter 提供字符串、JSON 和 Hash 缓存读写，以及基于 Redisson 的方法级分布式锁。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-redis-spring-boot-starter</artifactId>
</dependency>
```

通过 `spring.data.redis.*` 配置连接，注入 `StrongerRedisService`。调用 `redis.set("status:42", "paid", 5L, TimeUnit.MINUTES)` 后，5 分钟内可用 `redis.get("status:42")` 读到 `paid`。需要互斥时，在通过 Spring 代理调用的方法上添加 `@RedissonLock(keyTemplate = "job:sync")`。

连接配置、键前缀、缓存有效期和按订单号加锁的完整示例，见 [Redis Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-redis/README.md)。
