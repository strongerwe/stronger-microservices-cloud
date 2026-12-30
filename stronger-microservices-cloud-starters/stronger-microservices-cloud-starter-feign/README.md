# Feign Starter 接入指南

订单服务调用库存服务时，用订单响应头里的跟踪号可以查到两端日志。即使库存接口返回 HTTP 200，也能从摘要区分查询成功和库存不足。

[运行 Feign 示例](../../docking-example/README.md#feign) · [查看订单与库存应用](../../docking-example/feign-starter-example/)

## 1. 引入依赖

适用于 JDK 25、Spring Boot 3.5.11、Spring Cloud 2025.0.1 的同步 Spring Cloud OpenFeign 客户端。示例使用固定的本机地址，无需注册中心、网关、Redis 或数据库。

从源码接入时，在仓库根目录安装依赖。下面的命令显式包含框架 BOM，便于独立应用解析版本。已经执行过全仓 `mvn clean install` 可以跳过。

```bash
mvn -pl :stronger-microservices-cloud-dependencies,:stronger-microservices-cloud-feign-spring-boot-starter -am -DskipTests install
```

选择一种依赖管理方式，业务应用可以保留自己的版本号。

- 继承 [Stronger Parent](../../pom.xml)，见[订单应用 POM](../../docking-example/feign-starter-example/orders/pom.xml)。
- 保留业务 Parent，在 `dependencyManagement` 中导入[框架 BOM](../../stronger-microservices-cloud-dependencies/pom.xml)。编译和打包插件由业务项目管理，见[库存应用 POM](../../docking-example/feign-starter-example/inventory/pom.xml) 和[示例业务 Parent](../../docking-example/feign-starter-example/pom.xml)。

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

在调用方的 `dependencies` 中加入以下依赖。Starter 已包含 `spring-cloud-starter-openfeign`、`common` 和 `context-core`，不会自动扫描业务接口或安装入站过滤器。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-feign-spring-boot-starter</artifactId>
</dependency>
```

两端若需自动建立 Servlet 请求作用域，各自引入 `spring-boot-starter-web` 和 [Context Starter](../stronger-microservices-cloud-starter-context/README.md)。库存服务无需 Feign。非 Web 调用也可以用 `StrongerContextHolder.callWith` 绑定同步作用域。

## 2. 选定可信客户端

在启动类上添加 `@EnableFeignClients(clients = InventoryClient.class)`。应用已有扫描配置时，确保包含此接口即可。使用 `io.stronger.feign.autoconfigure.StrongerFeignClientConfiguration`，只在选定的接口上指定。下面是 [InventoryClient](../../docking-example/feign-starter-example/orders/src/main/java/example/orders/InventoryClient.java) 的关键声明。

```java
@FeignClient(name = "inventory", contextId = "stockRead", url = "${inventory.url}",
        configuration = StrongerFeignClientConfiguration.class)
```

在该接口内声明方法，`StockView` 是应用定义的库存明细，`WrapperResponse` 来自 `io.stronger.common`。

```java
@GetMapping("/stocks/{sku}")
WrapperResponse<List<StockView>> find(@PathVariable("sku") final String sku);
```

在[订单应用](../../docking-example/feign-starter-example/orders/src/main/java/example/orders/OrdersApplication.java)中注入 `InventoryClient inventory`，调用 `inventory.find("42")`。仅在目标固定且受信任的客户端上传播跟踪号。同名服务用不同的 `contextId` 隔离配置。不要将专用配置放进全局扫描或 `defaultConfiguration`，也不要允许调用方动态指定目的 URI。示例关闭重定向，超时单位为毫秒。

```properties
inventory.url=http://127.0.0.1:28082
spring.cloud.openfeign.client.config.stockRead.connectTimeout=2000
spring.cloud.openfeign.client.config.stockRead.readTimeout=3000
spring.cloud.openfeign.client.config.stockRead.followRedirects=false
```

订单服务默认忽略外部跟踪号。出站拦截器只读 `StrongerContextHolder.getTraceId()`，有绑定时替换同名头的全部旧值，无绑定时保留原请求。仅有 MDC 时不会补发跟踪号。组件不会复制 Cookie、Authorization、用户身份或其他入站头。宿主拦截器仍会运行，应避免重复写入同一个跟踪头。

[库存应用](../../docking-example/feign-starter-example/inventory/src/main/java/example/inventory/InventoryApplication.java)仅在本机演示中开启下列配置。实际部署前应确认入口受控，并在可信边界清洗外部跟踪头。跟踪号仅用于关联日志，不能用作身份凭据。

```properties
stronger.context.accept-incoming-trace-id=true
```

接收方优先采用合法的宿主 MDC，其次才是允许接收的合法单值。重复头、非法值和未开启信任的请求都回到本地生成策略。若关闭了接收方的信任，两个服务的编号可能不同。

## 3. 跑通订单和库存示例

示例是两个独立的 Maven 应用，版本均为 `1.4.2`。完成第 1 节的安装后，在仓库根目录执行以下命令。两个示例都只监听 `127.0.0.1`，使用模拟数据，只写构建目录和本机日志文件。

```bash
mvn -f docking-example/feign-starter-example/pom.xml clean package
```

在仓库根目录打开两个终端，先启动库存服务，再启动订单服务。

```bash
java -jar docking-example/feign-starter-example/inventory/target/inventory-1.4.2.jar
```

```bash
java -jar docking-example/feign-starter-example/orders/target/orders-1.4.2.jar
```

在第三个终端执行以下请求。若端口已占用，可通过 `--server.port` 修改，订单应用的 `--inventory.url` 也要指向对应库存端口。

```bash
curl -i -H 'X-Trace-Id: client-42' http://127.0.0.1:28081/orders/42
curl -i http://127.0.0.1:28081/orders/rejected
curl -i http://127.0.0.1:28081/orders/missing
```

| 请求 | 库存服务的响应 | 订单示例的响应 | 订单日志中的摘要 |
| --- | --- | --- | --- |
| `/orders/42` | 200，业务码 `"0"` | 200，`data` 第一项为 SKU `42`，可用数量 7 | `status=200 outcome=OK` |
| `/orders/rejected` | 200，业务码 `OUT_OF_STOCK` | 409，正文 `BUSINESS` | `status=200 outcome=BUSINESS`，含 `businessCode=OUT_OF_STOCK` |
| `/orders/missing` | 404 | 502，正文 `HTTP` | `status=404 outcome=HTTP` |

第一条请求的响应正文如下。日志中的 `outcome=OK` 表示调用成功，响应中的 `code` 是字符串 `"0"`。

```json
{"code":"0","message":"SUCCESS","data":[{"sku":"42","available":7}]}
```

409 和 502 由订单应用的异常处理方法决定。取第一条响应的 `X-Trace-Id`，它应当与 `client-42` 不同。在启动服务的目录用实际编号替换下面的 `T`。

```bash
grep -F '[traceId=T]' logs/orders.log logs/inventory.log
```

两端的日志片段如下，耗时随调用变化。

```text
orders.log     [traceId=T] ... client=stockRead method=find status=200 outcome=OK elapsedMs=18
inventory.log  [traceId=T] ... 校验库存
```

示例在 [orders 配置](../../docking-example/feign-starter-example/orders/src/main/resources/application.properties)和 [inventory 配置](../../docking-example/feign-starter-example/inventory/src/main/resources/application.properties)中使用 `logging.pattern.level` 显示 MDC。已有 Logback 配置时可以参考 [Logback 示例](../stronger-microservices-cloud-starter-log/docs/logback.xml) 中的 `%X{traceId:--}`。无需引入日志切面。验证完毕后在两个服务终端分别按 Ctrl+C 停止应用。

## 4. 处理响应与失败

`WrapperResponse.success(data)` 使用 [CommonApiError.SUCCESS](../../stronger-microservices-cloud-core/stronger-microservices-cloud-common/src/main/java/io/stronger/common/CommonApiError.java) 的业务码和文案。仅当方法最外层声明为 `WrapperResponse<T>` 时，Feign 才按同一枚举的 `getCode()` 判断成功。收到 `code="0"` 时原样返回包装对象，保留远端文案和数据。`data=null` 由业务解释。

默认使用宿主解码器，按方法声明保留泛型、包装和元素类型。普通 DTO 即使有 `code` 字段也按原类型处理。`Optional<T>`、`ResponseEntity<T>` 等外层容器仍由宿主解码。原始响应和流式下载不做业务判定。

默认失败以 `io.stronger.feign.RemoteCallException` 抛出。用 `getKind()` 判断分类，`getStatus()` 只在收到响应时提供状态，业务拒绝可用 `getBusinessCode()` 读取原始业务码。

| 情况 | 处理结果 |
| --- | --- |
| 2xx，包装业务码非空白且不等于 `"0"`，例如 `"OUT_OF_STOCK"` 或 `"OK"` | `BUSINESS`，保留业务码 |
| 非 2xx，例如 401、404、503 | `HTTP`，保留状态。默认 404 即使声明 `Optional` 也会失败，显式 `dismiss404` 遵循宿主设置 |
| 204 或 2xx 空正文 | `void` 正常结束，`Optional<T>` 返回空值，必需对象为 `EMPTY` |
| 坏 JSON、类型错误或包装缺少有效业务码 | `DECODE` |
| 可识别的连接或读取超时 | `TIMEOUT`，收到响应后读取超时仍保留原状态 |
| 连接拒绝等传输错误 | `TRANSPORT` |

**写入超时后，下游可能已经执行。** 组件不会增加重试。重试器、HTTP 客户端、代理和重定向策略仍由应用配置。写操作应按业务键核对结果并做好幂等处理，避免直接重发。

## 5. 调整开关与扩展

| 配置项 | 默认值 | 作用 |
| --- | --- | --- |
| `stronger.feign.enabled` | `true` | 设为 `false` 后，选定客户端停止传播、失败转换和摘要，仍可原生调用 |
| `stronger.feign.trace-enabled` | `true` | 仅控制出站跟踪头，不影响分类和摘要 |
| `stronger.feign.trace-id-header` | `X-Trace-Id` | 改用 `X-Request-Id` 时，接收方也要设置 `stronger.context.trace-id-header=X-Request-Id` |
| `stronger.feign.summary-enabled` | `true` | 关闭后仍传播跟踪号并处理失败 |

启用传播时，头名最长 64 位，忽略大小写匹配 `X-(?:[A-Za-z0-9]+-)*(?:Trace|Request)-Id`。调用方的入站头名与出站头名分别配置。

每个增强的远程方法调用在 `io.stronger.feign.StrongerCallCapability` 下输出一条 INFO 摘要。未收到响应时显示 `status=-`。业务码仅在匹配 `[A-Za-z0-9_-]{1,32}` 时输出。使用固定且无敏感信息的客户端标识和业务码。摘要与组件生成的异常消息不含 URL、头、正文或远端错误文案。原始原因链可能包含这些信息，应单独管理堆栈、访问日志和 Feign 报文日志。

在客户端自己的配置类中声明覆盖项，通过 `configuration = {StrongerFeignClientConfiguration.class, InventoryConfig.class}` 绑定。让 `InventoryConfig` 留在全局扫描范围外，避免影响其他客户端。

- 现有 `Decoder` 和 `ErrorDecoder` 仍然生效。未识别的异常沿原路径抛出，摘要使用 `ERROR`。
- 提供一个 `io.stronger.feign.RemoteFailureMapper` Bean 即可替换默认映射。下面的方法将库存不足转为应用可识别的本地异常，其他分类保留原异常。
- 使用同名的 `strongerTraceInterceptor`（`RequestInterceptor`）或 `strongerCallCapability`（`Capability`）可以分别替换传播或调用处理。替换整个 Capability 后，分类和摘要由自定义实现负责。

```java
@Bean
RemoteFailureMapper inventoryFailureMapper() {
    return failure -> {
        if (failure.getKind() == RemoteCallException.Kind.BUSINESS
                && "OUT_OF_STOCK".equals(failure.getBusinessCode())) {
            return new IllegalStateException("库存不足", failure);
        }
        return failure;
    };
}
```

## 6. 验证与退出

在仓库根目录运行以下命令。测试会启动临时回环 HTTP 服务，覆盖请求头、真实响应、并发和写入后超时，使用模拟数据，无需外部业务服务。独立应用的文件日志按第 3 节另行核对。

```bash
mvn -pl :stronger-microservices-cloud-feign-spring-boot-starter -am clean verify
```

退出前先让应用能处理原生返回值与异常，包括 HTTP 200 的业务拒绝。设置 `stronger.feign.enabled=false` 重启验证。完全移除时，显式保留 `org.springframework.cloud:spring-cloud-starter-openfeign`、接口和扫描，按需直接依赖 `io.stronger:stronger-microservices-cloud-common`。移除专用配置、异常处理、Feign Starter 和 `stronger.feign.*`，按需关闭下游的入站信任并重启。复测成功和失败调用，确认不再出现组件摘要。组件不创建独立线程池、连接池或持久化数据。
