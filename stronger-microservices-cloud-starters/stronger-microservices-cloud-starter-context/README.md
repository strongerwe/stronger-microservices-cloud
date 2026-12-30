# Context Starter 接入指南

一次下单请求经过 Controller 和 Service，两个方法都能通过 `StrongerContextHolder.getTraceId()` 读到同一跟踪号。默认响应头为 `X-Trace-Id`。若两个方法还使用了 [Log Starter](../stronger-microservices-cloud-starter-log/README.md)，可用这个值检索两组日志。

[运行 Context 示例](../../docking-example/README.md#context) · [查看请求与嵌套作用域代码](../../docking-example/context-starter-example/src/main/java/example/context/TraceController.java)

## 1. 接入应用

使用 JDK 25、Spring Boot 3.5.11 和框架版本 `0.0.1-SNAPSHOT`。应用自行提供 Servlet Web 环境，例如引入 `spring-boot-starter-web`。Context 无需数据库、Redis 或 Log Starter。

从源码接入时，在仓库根目录执行 `mvn clean install`。应用可以继承 [Stronger Parent](../../pom.xml)，也可以保留业务 Parent 并导入以下 [BOM](../../stronger-microservices-cloud-dependencies/pom.xml)。两种方式都保留应用自己的版本号。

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

在 `dependencies` 中加入以下依赖，无需额外扫描框架包。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-context-spring-boot-starter</artifactId>
</dependency>
```

只导入 BOM 不会启用组件。仅需手动创建同步作用域时，可单独依赖 `stronger-microservices-cloud-context-core`，它只依赖 JDK 和 SLF4J API。非 Servlet 应用不会自动创建过滤器、生成器或解析器。

## 2. 验证一次请求

在已有的 `@RestController` 中加入以下方法。使用 `io.stronger.context.StrongerContextHolder` 和 Spring MVC 的 `@GetMapping`。

```java
@GetMapping("/trace")
public String trace() {
    return StrongerContextHolder.getTraceId();
}
```

启动应用，在终端连续执行两次以下命令。示例假设应用监听本机 8080 端口，且宿主未提前设置 MDC 跟踪号。

```bash
curl -i -H 'X-Trace-Id: client-42' http://127.0.0.1:8080/trace
```

每次响应正文与 `X-Trace-Id` 的值一致。默认忽略 `client-42`，两次应得到不同的 32 位小写十六进制值。以下示例省略其他响应头。

```http
HTTP/1.1 200
X-Trace-Id: 493e5da32a1646c388d880873df5acb8

493e5da32a1646c388d880873df5acb8
```

## 3. 来源与响应头

以下配置展示默认值，可全部省略。

```yaml
stronger:
  context:
    enabled: true
    trace-id-header: X-Trace-Id
    accept-incoming-trace-id: false
    write-response-header: true
```

过滤器依次检查以下来源。跟踪号须完整匹配 `[A-Za-z0-9_-]{1,64}`。

1. **宿主 MDC**。优先使用宿主为本次请求设置的合规 `traceId`。宿主过滤器应先于本组件运行，验证自己的来源，并负责退出时清理。组件无法从值本身判断它是否来自上一次请求。
2. **可信上游**。只有设置 `accept-incoming-trace-id: true` 才会读取指定请求头。仅接受一个合规值。重复头、逗号合并的多值、空白和非法字符均会触发本地生成。
3. **本地生成**。默认生成移除连字符的随机 UUID。自定义解析器拒绝候选或抛出普通异常时进入生成流程。自定义生成器失败或输出非法时使用内置生成器。

**启用可信上游前**，请确保应用只接受来自可信入口的流量，且入口已清洗并重写外部请求头。格式校验无法判断调用方身份。跟踪号仅用于关联，不得承载凭据或用作授权、幂等依据。

例如，将 `trace-id-header` 改为 `X-Request-Id`，并开启 `accept-incoming-trace-id`。在受控测试环境中模拟上游请求。

```bash
curl -i -H 'X-Request-Id: order-42' http://127.0.0.1:8080/trace
```

宿主未提供有效 MDC 时，正文和响应头 `X-Request-Id` 均为 `order-42`。读写共用同一头名。头名最长 64 位，忽略大小写，须匹配 `X-(?:[A-Za-z0-9]+-)*(?:Trace|Request)-Id`，例如 `X-Orders-Trace-Id`。组件启用时，非法头名会阻止启动并提示属性名。

过滤器在进入业务链前写响应头。已有同名响应头或响应已提交时会跳过写入，已有响应头不参与跟踪号选择。业务重置响应或网关改写也可能使最终响应头与业务读取值不同。设置 `write-response-header: false` 仅停用回写，请求内仍可查询。

## 4. 关联日志与作用域

在不同 Spring Bean 的公开方法上分别加 `@AopLog`，通过代理从 Controller 调用 Service。使用支持 MDC 的后端（如 Logback），按响应跟踪号搜索应用日志。两个方法各有一条入参、一条响应和各自的耗时，操作事件也使用该跟踪号。字段排除示例见 [Log Starter 指南](../stronger-microservices-cloud-starter-log/README.md)。

- Context 在同步回调中管理 MDC 的 `traceId`，结束后只恢复这一项。业务新增的其他键会保留。请避免在回调中自行改写 `traceId`。没有可用的 MDC 后端时，Holder 仍可查询，方法日志可能各用不同的标识。
- 默认仅绑定初始 Servlet `REQUEST`。同步转发可沿用外层值。独立的 `ASYNC` 和 `ERROR` 派发不会重新绑定。组件不负责向线程池、WebFlux 或下游服务传播跟踪号。
- 没有绑定时，`getTraceId()` 返回 `null`，即使宿主 MDC 中存在跟踪号。显式调用 `callWith` 可以临时切换标识。正常返回和异常退出都会恢复外层值。

```java
String inner = StrongerContextHolder.callWith(
        new io.stronger.context.StrongerContext("order-42"),
        StrongerContextHolder::getTraceId);
```

## 5. 替换、关闭与移除

在业务配置类中提供同类型 Bean 即可替换默认生成器。示例使用 `io.stronger.context.TraceIdGenerator` 和 Spring 的 `@Bean`。

```java
@Bean
public TraceIdGenerator orderTraceIdGenerator() {
    return () -> "order-" + TraceIdGenerator.randomTraceId();
}
```

| 默认 Bean | 业务接管方式 |
| --- | --- |
| `strongerTraceIdGenerator` | 提供 `TraceIdGenerator`。生成结果仍须符合长度和字符要求。 |
| `strongerTraceIdResolver` | 提供 `io.stronger.context.autoconfigure.TraceIdResolver`。只会收到已通过校验的单值，可进一步筛选或映射。返回 `null` 表示放弃该值。 |
| `strongerContextFilterRegistration` | 默认注册一个 `io.stronger.context.autoconfigure.StrongerContextFilter`，映射 `/*`、顺序 0、仅处理 `REQUEST`。可提供该类型 Bean 或同名注册项，由宿主管理映射与顺序。 |

同一扩展有多个候选时，用 `@Primary` 指定默认实现。无法选出唯一候选时自动装配会报告冲突。过滤器不读取业务参数或请求体，不重试业务调用，也不转换业务异常。

设置 `stronger.context.enabled=false` 停用默认装配，宿主自行注册的 Bean 仍由宿主管理。Log Starter 可继续独立工作。反过来，设置 `stronger.log.enabled=false` 不影响 Context。彻底移除 Context 时，先删除业务对 Holder、扩展和其他 Context API 的引用，再删除 Starter 依赖和配置，重新构建并启动应用。

## 6. 运行验证

在仓库根目录执行以下命令。测试会在本机回环地址的随机端口启动临时 Servlet 应用，向其发送模拟请求，在临时目录核对日志文件和测试回调。无需外部数据服务，不调用远端日志服务。

```bash
mvn -pl :stronger-microservices-cloud-context-spring-boot-starter -am clean verify
```

预期 Maven 报告 `BUILD SUCCESS`。测试涵盖重复请求头、单线程复用、嵌套恢复、异常退出、响应头开关、配置退让和两组日志关联。接入自己的应用后，还应按第 2、3 节验证实际入口是否清洗请求头、宿主是否提前设置 MDC 及最终响应头是否被改写。
