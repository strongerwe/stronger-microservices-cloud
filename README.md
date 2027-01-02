# stronger-microservices-cloud

Stronger 是基于 JDK 25 和 Spring Boot 3.5.11 的 Java 微服务基础框架。核心模块提供统一响应、业务异常、基础实体、实体与响应转换、分页与排序、字典批量解析和 Excel 单表读写。应用可按需引入 Starter，为响应补充字典标签、关联跨服务请求、处理 Feign 调用失败、记录方法日志、读写 Redis 缓存或使用分布式锁。

从源码接入时，在仓库根目录执行 `mvn clean install`。业务项目继承 [Stronger Parent](pom.xml) 或导入[框架 BOM](stronger-microservices-cloud-dependencies/pom.xml) 后，在 `dependencies` 中添加所需的组件。

可运行的[对接示例](docking-example/README.md)包含命令行示例和 Starter 的 HTTP 请求。

## 实体与响应转换

Convert Core 通过 MapStruct 在编译时生成转换实现。应用单独定义 API 响应，详情、列表和分页复用同一套字段映射。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-convert-core</artifactId>
</dependency>
```

在声明转换接口的模块启用 `mapstruct-processor`。配置和写入字段限制见 [Convert Core 接入指南](stronger-microservices-cloud-core/stronger-microservices-cloud-convert-core/README.md)。

## 分页与排序

Pagination Core 只依赖 JDK 25。用 `PageRequest<Q>` 接收查询条件，调用 `PagePolicy.resolve` 校验页码、页长和排序字段，查询后用 `PageResult.map` 转换每行并保留分页信息。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-pagination-core</artifactId>
</dependency>
```

排序规则、精确计数和无总数导出见[分页接入指南](stronger-microservices-cloud-core/stronger-microservices-cloud-pagination-core/README.md)。

## MyBatis Starter 接入指南

已有单数据源和 Mapper 的 Spring Boot 应用可直接接入 MyBatis-Plus 分页。Starter 复用官方会话工厂，自动提供缺少的分页插件，并在启动时检查实际插件链。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-mybatis-spring-boot-starter</artifactId>
</dependency>
```

通过 `MybatisPlusPages.selectPage` 调用 BaseMapper 或 XML。运行[订单示例](docking-example/README.md#mybatis-starter)，两种查询的第二页都应返回 103、102，总数为 5。

方言、宿主插件与关闭方式见 [MyBatis Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-mybatis/README.md#mybatis-starter)。

## MyBatis-Plus 分页

自行管理分页插件的应用可以单独引入 MyBatis Core，通过 `MybatisPlusPages.selectPage` 查询列表，通过 `selectBatch` 免计数取行。MyBatis Starter 已包含此构件。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-mybatis-core</artifactId>
</dependency>
```

插件依赖、列映射及一对多查询见 [MyBatis Core 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-mybatis/README.md)。

## MyBatis JSON 列表映射

使用 `StringListJsonTypeHandler` 或 `LongListJsonTypeHandler` 按列读写 VARCHAR 中的 JSON 数组。支持普通 MyBatis XML 和 MyBatis-Plus 字段注解，可独立于分页使用。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-mybatis-json</artifactId>
</dependency>
```

字段配置、空值处理及读写示例见 [MyBatis JSON 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-mybatis/README.md#json-列表映射)。

## 字典批量解析

Dict Core 只依赖 JDK 25。调用 `DictResolver.resolve(keys)` 一次解析整页编码。混合路由在本地查找 `sys.` 系统枚举，仅将去重后的业务键交给业务提供方。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-dict-core</artifactId>
</dependency>
```

枚举注册、业务字典刷新与异常处理见[字典接入指南](stronger-microservices-cloud-core/stronger-microservices-cloud-dict-core/README.md)。

## Excel 单表读写

Excel Core 使用显式列定义读写单工作表 XLSX。调用 `ExcelIO.read` 分批校验并保存数据，调用 `ExcelIO.write` 从迭代器逐行导出。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-excel-core</artifactId>
</dependency>
```

列映射、失败后对账和分页字典示例见 [Excel Core 接入指南](stronger-microservices-cloud-core/stronger-microservices-cloud-excel-core/README.md)。

如需字典下拉、按标签反查或同时展示编码和名称，直接引入 `stronger-microservices-cloud-excel-dict`。它包含 Excel Core 和 Dict Core，支持系统枚举和业务字典。候选授权和模板示例见 [Excel Dict 接入指南](stronger-microservices-cloud-core/stronger-microservices-cloud-excel-dict/README.md)。

## Excel Starter 接入指南

在 Spring Boot 应用中用同一个 JavaBean 生成 XLSX 模板、导出数据和分批导入。Servlet MVC 应用还可直接下载附件。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-excel-spring-boot-starter</artifactId>
</dependency>
```

用 `@ExcelSheet` 和 `@ExcelColumn` 声明工作表和列，注入 `StrongerExcel`，调用 `writeTemplate` 后打开文件核对表头。需要下拉或反查时再添加 `@ExcelDict`。

字典授权、批次进度及中文附件下载示例见 [Excel Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-excel/README.md)。

## Dict Starter 接入指南

Dict Starter 在 Spring MVC 写出 JSON 前批量解析字典。系统枚举在本地查询，业务字典通过应用提供的一个 `DictProvider` 批量读取。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-dict-spring-boot-starter</artifactId>
</dependency>
```

在控制器方法上添加 `@DictTranslate`，用 `@EnumDict` 或 `@BizDict` 标记编码字段。请求接口后可同时看到原码和对应的标签属性，例如 `status` 与 `statusLabel`。

枚举注册、业务方法接入和 Jackson 追加字段示例见 [Dict Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-dict/README.md)。

## Context Starter 接入指南

Context Starter 为一次同步 Servlet 请求提供跟踪号。应用提供 Servlet Web 环境，默认忽略外部传入的跟踪号。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-context-spring-boot-starter</artifactId>
</dependency>
```

在请求处理方法中调用 `StrongerContextHolder.getTraceId()`，默认可在响应头 `X-Trace-Id` 中找到同一个值。配合支持 MDC 的日志后端和 Log Starter，可用该值查找多个方法的日志。

可信上游接入、响应头开关和自定义生成器用法，见 [Context Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-context/README.md)。

## Feign Starter 接入指南

Feign Starter 为指定的同步 Spring Cloud OpenFeign 客户端传播跟踪号、区分调用失败并记录摘要。应用自行注册客户端，选择固定且可信的下游。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-feign-spring-boot-starter</artifactId>
</dependency>
```

在目标接口的 `@FeignClient` 上设置 `configuration = StrongerFeignClientConfiguration.class`。调用成功后按客户端的 `contextId` 查找含有 `status=200 outcome=OK` 的摘要。

订单与库存双服务示例、跟踪号信任策略和异常处理，见 [Feign Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-feign/README.md)。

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
