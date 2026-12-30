# Log Starter 接入指南

应用引入 Starter 后，给 Spring Bean 的公开同步方法加上 `@AopLog`，即可在应用日志中查看一次调用的入参、响应、耗时或异常类型。组件不依赖数据库、Redis 和远程操作日志服务。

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

## 3. 配置与替换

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

应用可声明带有 `@Aspect` 的 `LogAspect` 子类 Bean。框架按类型退让，替换切面不影响文件名初始化。自定义切面如需相同长度限制，可通过构造方法显式调用 `super(maxLength)`。

## 4. 数据边界

- 默认跳过 `password`、`oldPassword`、`newPassword`、`confirmPassword`。使用 `excludeParamNames` 指定额外的绑定名及 JSON 字段名。建议使用明确的绑定名。仅导入 BOM 不会设置编译选项，缺少可靠名称的独立标量参数会被跳过。
- `@RequestHeader` 和 `@CookieValue` 绑定的实参、上传内容、流和异常对象不参与正文采集。路径变量被排除或禁用入参采集时，事件 URL 使用可用的路由模板，否则省略。
- `isSaveRequestData = false` 关闭请求正文，`isSaveResponseData = false` 关闭响应正文和异常业务码。普通异常记录类型，业务异常可额外记录符合 `[A-Za-z0-9_-]{1,32}` 的业务码。组件不打印异常消息、原因链及堆栈。
- 文件内容和事件都先过滤再截断。事件中的请求和响应各最多 2000 个字符，URL 最多 255 个字符。输出限制不会减少业务响应或保证序列化时的内存上限。
- 字段过滤无法识别任意文本里夹带的敏感信息。原始文本或包含敏感自由文本的接口应关闭相应一侧的正文采集。应用自行输出的日志和网关访问日志需另行处理。

## 5. 从旧模块迁移

1. 删除 `stronger-microservices-cloud-log`，替换成新 Starter。旧坐标已移出 BOM，避免新旧 JAR 同时出现。原 `@AopLog` 包名和用法保留。
2. 业务自行使用数据库实体或 MyBatis-Plus 时，显式声明所需依赖。
3. 覆写过保存方法的子类将 `SysOperLog` 参数改成 [OperationLogEvent](stronger-microservices-cloud-log-core/src/main/java/io/stronger/log/event/OperationLogEvent.java)，保留 `@Override` 后重新编译。默认保存方法仍为 TODO，当前不会持久化。

```java
@Override
protected void saveOperLog(final OperationLogEvent event) {
    // 在此接收已过滤的只读事件。
}
```

事件通过 `traceId()`、`requestData()`、`responseData()`、`durationMillis()`、`status()`、`exceptionType()` 和 `businessCode()` 等访问器提供调用信息。回调同步执行，常规回调异常不会替换业务返回或异常。原有依赖异常原文的检索和告警规则也应调整。

在仓库根目录运行 `mvn -pl :stronger-microservices-cloud-log-spring-boot-starter -am test`。在消费应用检查 `mvn dependency:tree -Dscope=runtime`，核对切面只有一份，验证一次成功调用和一次失败调用。若需回退，先关闭默认采集，再恢复原 BOM、原坐标及子类签名并重新构建。旧版存在请求头和异常消息泄露风险，修复前应保持关闭。
