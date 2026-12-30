# Log Starter 接入指南

应用引入 Starter 后，给 Spring Bean 的公开同步方法加上 `@AopLog`，即可在应用日志中查看一次调用的入参、响应、耗时或异常类型。组件不依赖数据库、Redis 和远程操作日志服务。

[运行 Log 示例](../../docking-example/README.md#log) · [查看 Map 与嵌套 DTO 示例代码](../../docking-example/log-starter-example/src/main/java/example/log/OrderController.java)

## 1. 接入应用

当前工程使用 JDK 25、Spring Boot 3.5.11 和框架版本 `0.0.1-SNAPSHOT`。从源码接入时，在仓库根目录执行 `mvn clean install`。业务工程可以继承 `io.stronger:stronger-microservices-cloud`，也可以保留原 Parent，在 `dependencyManagement` 中导入以下 BOM。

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

两种方式都在应用的 `dependencies` 中添加以下依赖，业务版本独立。Servlet 环境由应用提供，例如使用 `spring-boot-starter-web`。无需手动扫描框架包。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-log-spring-boot-starter</artifactId>
</dependency>
```

只需要注解和核心 API 时，可单独引入 `stronger-microservices-cloud-log-core`。仅导入 BOM 或只引入核心都不会注册默认切面或设置日志文件名。

## 2. 记录一次调用

在已有的 `@RestController` 中增加方法。以下两种写法都处理 `POST /orders`，任选一种即可。示例使用 `io.stronger.log.annotation.AopLog` 和 Spring MVC 的 `@PostMapping`、`@RequestBody`。

调用必须经过 Spring 代理。同类内部直接调用不会触发切面。已有 MDC `traceId` 时复用该值，缺少时只为本次调用生成标识，不写回 MDC。正常返回错误码仍属于正常返回，抛出的原异常继续交给调用方处理。

### 2.1 Map 入参

```java
@AopLog(title = "提交订单", excludeParamNames = {"mobile", "token"})
@PostMapping("/orders")
public Map<String, String> submit(@RequestBody final Map<String, String> order) {
    return Map.of("orderId", order.get("orderId"), "state", "accepted");
}
```

对 `/orders` 发送 JSON 请求，包含 `orderId` 和模拟的 `mobile`。在日志中搜索 `submit|提交订单`，核对同一次调用的两行记录。示例省略宿主日志前缀。

```text
OrderController.submit|提交订单[示例标识]请求入参:{"orderId":"42"}
OrderController.submit|提交订单[示例标识]响应结果[2ms]:{"orderId":"42","state":"accepted"}
```

### 2.2 自定义 Request 和嵌套 DTO

`excludeParamNames` 直接填写 Fastjson2 序列化时的字段名，区分大小写。例如，要排除请求中的 `token` 和收件人 DTO 中的 `mobile`，填写 `{"token", "mobile"}`。普通 JavaBean 和下面的 `record` 写法相同，DTO 上无需额外注解。

```java
public record SubmitOrderRequest(String orderId, String token, ReceiverDTO receiver) {}
public record ReceiverDTO(String city, String mobile) {}
public record SubmitOrderResponse(String orderId, String state) {}

@AopLog(title = "提交订单", excludeParamNames = {"token", "mobile"})
@PostMapping("/orders")
public SubmitOrderResponse submit(@RequestBody final SubmitOrderRequest request) {
    return new SubmitOrderResponse(request.orderId(), "accepted");
}
```

向 `POST /orders` 发送以下 JSON。

```json
{
  "orderId": "42",
  "token": "demo-token",
  "receiver": {"city": "杭州", "mobile": "demo-mobile"}
}
```

日志保留 `orderId` 和 `receiver.city`，业务方法仍能读取原始的 `token` 和 `receiver.mobile`。

```text
OrderController.submit|提交订单[示例标识]请求入参:{"orderId":"42","receiver":{"city":"杭州"}}
OrderController.submit|提交订单[示例标识]响应结果[2ms]:{"orderId":"42","state":"accepted"}
```

| 想从日志中排除的内容 | 注解中的写法 |
| --- | --- |
| 仅额外排除令牌（仍会记录手机号） | `excludeParamNames = "token"` |
| 令牌和所有层级的手机号，包括集合元素中的同名字段 | `excludeParamNames = {"token", "mobile"}` |
| 令牌和整个收件人对象（包括城市） | `excludeParamNames = {"token", "receiver"}` |

请求和响应日志共用这份排除名单，实际业务响应保持不变。当前不支持按路径匹配，填写 `"receiver.mobile"` 无法排除嵌套的手机号。若 `sender` 和 `receiver` 都有 `mobile`，填写 `"mobile"` 会同时排除两处。

## 3. 配置与扩展

```yaml
spring:
  application:
    name: orders
stronger:
  log:
    enabled: true
    max-length: 3096
```

| 设置 | 行为 |
| --- | --- |
| `stronger.log.enabled` | 默认开启。设置为 `false` 后框架不创建默认切面或提供文件名，业务自己声明的 Bean 和日志配置仍有效 |
| `stronger.log.max-length` | 每次入参或响应的日志正文上限，默认 3096 个字符。负数按 0 处理。截断提示中的总长度按过滤后的文本计算 |
| `logging.file.name`、`logging.file.path`、`logging.config` | 宿主配置任一项后由宿主决定文件位置。都未设置时默认写入 `logs/orders.log`，无应用名时为 `logs/stronger.log` |
| Servlet API | 缺失时不启用默认切面和文件配置。有 Servlet API 的非 Web 应用仍符合类路径条件 |
| `spring.aop.auto=false` | 没有其他代理配置时不触发采集。文件名初始化独立于切面代理 |

### 用 Logback 在普通日志中显示 traceId（可选）

使用 Logback 时，可以让普通的 `log.info(...)` 也带上当前线程的 MDC `traceId`。该值可由应用自行设置，或由 Context Starter 在同步请求期间提供。无需添加 `@AopLog`。以下两种方式任选一种。

**已有日志配置**　只在需要展示编号的文本 `pattern` 中加入 `[traceId=%X{traceId:--}]`。例如，只改文件输出端的格式，保留控制台、日志级别、文件位置、滚动和脱敏规则。已有相同字段时直接复用，无需再添加字段或输出端。

```xml
<pattern>%d{HH:mm:ss.SSS} %-5level [traceId=%X{traceId:--}] %logger - %msg%n</pattern>
```

**新建日志配置**　将 [logback.xml](docs/logback.xml) 复制到应用的 `src/main/resources/logging/logback.xml`，在 `application.yml` 中显式指定它。示例不随 Starter 打包，仅复制到这个子目录也不会自动启用。

```yaml
logging:
  config: classpath:logging/logback.xml
```

完整示例以 INFO 为根级别，控制台和文件使用相同的 UTF-8 格式。指定 `logging.config` 后，Starter 不再提供默认文件名。示例读取 Spring Boot 提供的 `LOG_FILE`。未另设同名系统变量时，相对路径从应用工作目录算起。

| 选用完整示例后的文件设置 | 活动文件 |
| --- | --- |
| 未设置文件名和目录 | `logs/application.log` |
| `logging.file.name=custom/orders.log` | `custom/orders.log` |
| 仅设置 `logging.file.path=orders` | `orders/spring.log` |

文件按天滚动，单日内达到 10 MB 阈值后分卷，归档名形如 `application.log.2026-12-30.0.gz`。请为每个实例分配独立、可写的文件。示例不自动清理归档，部署前请设置保留策略和磁盘容量告警。

**验证输出**　在当前线程没有 `traceId` 的测试方法中运行以下代码。已有请求上下文时直接记录业务日志即可，避免覆盖原编号。

```java
final var log = org.slf4j.LoggerFactory.getLogger("OrderService");
log.info("BEFORE");
try (final var ignored = org.slf4j.MDC.putCloseable("traceId", "order-42")) {
    log.info("校验库存");
}
log.info("AFTER");
```

使用完整示例时，控制台和活动文件应各出现以下三条记录，这里省略时间和线程名。

```text
INFO  [traceId=-] OrderService - BEFORE
INFO  [traceId=order-42] OrderService - 校验库存
INFO  [traceId=-] OrderService - AFTER
```

- `%X{traceId:--}` 只读取 MDC。缺少键时显示 `-`，显式空字符串仍为空。布局不会生成、写回或跨线程传递编号，也不会清洗输入。只将可信、可公开的单行标识放入 MDC。
- `@AopLog` 的正文保留调用编号。已有 MDC 时，同一行的前缀和正文可能各出现一次相同编号。缺少 MDC 时，前缀显示 `-`，正文和操作事件仍共用本次调用的编号。关闭 `stronger.log.enabled` 不会停用应用选用的 XML。

**启动失败时**　先对照启动诊断检查 `logging.config`，不要依赖自动回退。使用 `classpath:` 时，仅把 XML 放在工作目录下无效。以 Spring Boot 可执行包 `orders.jar` 为例，运行 `jar tf orders.jar`，检查清单中是否有 `BOOT-INF/classes/logging/logback.xml`。

**退出示例**　移除新增片段，或恢复原日志配置及引用并移除新增的 XML 副本。重启后核对格式和文件位置，保留历史日志及归档。

### 自定义操作日志回调（可选）

只需查看日志文件时，使用默认切面即可。默认实现不持久化操作日志，也不调用远程服务。

需要处理每次调用产生的 [OperationLogEvent](stronger-microservices-cloud-log-core/src/main/java/io/stronger/log/event/OperationLogEvent.java) 时，将标有 `@Aspect` 的 `LogAspect` 子类注册为 Spring Bean，并在子类中覆写以下方法。

```java
@Override
protected void saveOperLog(final OperationLogEvent event) {
    // 在此接收已过滤的只读事件。
}
```

回调在业务方法返回或抛出异常后同步执行。可以通过 `event.traceId()` 关联日志，通过 `event.requestData()` 和 `event.responseData()` 读取过滤、截断后的正文。回调抛出的常规异常不会改变业务返回值或替换业务异常。

应用注册自定义切面后，框架不再创建默认切面，日志文件配置仍然生效。启用自动配置时，可在子类构造方法中注入 `final LogProperties properties` 并调用 `super(properties.maxLength())`，沿用 `stronger.log.max-length` 的设置。

## 4. 数据边界

- 默认跳过 `password`、`oldPassword`、`newPassword`、`confirmPassword`。使用 `excludeParamNames` 指定额外的绑定名及 JSON 字段名。建议使用明确的绑定名。仅导入 BOM 不会设置编译选项，缺少可靠名称的独立标量参数会被跳过。
- `@RequestHeader` 和 `@CookieValue` 绑定的实参、上传内容、流和异常对象不参与正文采集。路径变量被排除或禁用入参采集时，事件 URL 使用可用的路由模板，否则省略。
- `isSaveRequestData = false` 关闭请求正文，`isSaveResponseData = false` 关闭响应正文和异常业务码。普通异常记录类型，业务异常可额外记录符合 `[A-Za-z0-9_-]{1,32}` 的业务码。组件不打印异常消息、原因链及堆栈。
- 文件内容和事件都先过滤再截断。事件中的请求和响应各最多 2000 个字符，URL 最多 255 个字符。输出限制不会减少业务响应或保证序列化时的内存上限。
- 字段过滤无法识别任意文本里夹带的敏感信息。原始文本或包含敏感自由文本的接口应关闭相应一侧的正文采集。应用自行输出的日志和网关访问日志需另行处理。

## 5. 验证接入

使用第 3 节开头的配置启动应用，默认在 `logs/orders.log` 中检查以下结果。若选用了 Logback 示例，按第 3 节的路径表查找活动文件。

1. 发送第 2.2 节的请求，确认同一调用标识下各有一条入参和响应日志，且两条日志都不含 `demo-token` 或 `demo-mobile`。
2. 通过 Spring 代理调用一个标有 `@AopLog` 且会抛出异常的测试方法，确认切面输出的异常日志包含调用标识、耗时和异常类型，且不含异常消息和堆栈。

在框架仓库根目录运行 `mvn -pl :stronger-microservices-cloud-log-spring-boot-starter -am test`，可验证切面、字段过滤和日志文件输出。
