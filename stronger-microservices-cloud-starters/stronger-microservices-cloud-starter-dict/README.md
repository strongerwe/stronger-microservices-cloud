# Dict Starter 接入指南

在 Spring MVC 控制器方法上添加 `@DictTranslate`，即可在返回 JSON 前为整页订单补充标签。状态来自系统枚举，渠道来自可编辑的业务字典。两个编码即使同为 `"01"`，也能分别得到“已支付”和“小程序”。

只需要手动查询时可以单独使用 [Dict Core](../../stronger-microservices-cloud-core/stronger-microservices-cloud-dict-core/README.md)。想直接运行示例，可跳到[订单接口与四条请求](../../docking-example/README.md#dict)。

## 1. 引入依赖

使用 JDK 25、Spring Boot 3.5.11 和 Servlet MVC。应用提供 Web 环境和 JSON 转换器。继承 [Stronger Parent](../../pom.xml) 或在自己的 `dependencyManagement` 中导入 [Stronger BOM](../../stronger-microservices-cloud-dependencies/pom.xml)，业务项目可以保留自己的版本。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-dict-spring-boot-starter</artifactId>
</dependency>
```

直接返回对象或列表只需上述框架依赖。若使用 `WrapperResponse`，再引入 `io.stronger:stronger-microservices-cloud-common`。完整 POM 见[示例项目](../../docking-example/dict-starter-example/pom.xml)。

若应用只使用 Fastjson2，可在应用引入 `com.alibaba.fastjson2:fastjson2-extension-spring6:2.0.58`。使用 `com.alibaba.fastjson2.support.spring6.http.converter.FastJsonHttpMessageConverter` 时，明确声明 JSON 媒体类型，避免客户端未指定 `Accept` 时选中通配类型。已有转换器时调整现有配置即可。

```java
@Bean
FastJsonHttpMessageConverter fastJson() {
    final var converter = new FastJsonHttpMessageConverter();
    converter.setSupportedMediaTypes(List.of(MediaType.APPLICATION_JSON));
    return converter;
}
```

## 2. 在字段上区分来源

注解和 `DictOutput` 位于 `io.stronger.dict.annotation`，`DictEnum`、`DictKey`、`DictProvider` 和 `DictResolver` 位于 `io.stronger.dict`。

**系统字典**随应用发布。在实现 `DictEnum` 的[订单状态枚举](../../docking-example/dict-starter-example/src/main/java/example/dict/OrderStatus.java)上添加 `@SystemDict("sys.order_status")`，通过 `getCode()` 和 `getLabel()` 提供编码及标签。应用启动时建立只读索引。只用系统字典时无需业务 Bean、Redis 或数据库。

**业务字典**由应用提供查询。在响应对象上使用 `@BizDict("channel")` 指定业务类型。下面的字段片段可以放在同一个 VO 里。编码需要 getter，标签需要 setter 和供 JSON 输出的 getter。

```java
@EnumDict(OrderStatus.class)
private String status;
private String statusLabel;

@BizDict("channel")
private String channel;
private String channelLabel;
```

默认在 Java 属性名后加 `Label`。已有属性名不同，可用 `@BizDict(value = "channel", target = "channelName")` 或 `@EnumDict(value = OrderStatus.class, target = "stateName")`。两种来源不能标记在同一字段。示例将[原码](../../docking-example/dict-starter-example/src/main/java/example/dict/OrderCodes.java)和[可写标签](../../docking-example/dict-starter-example/src/main/java/example/dict/OrderVO.java)分开，方便比较两种输出方式。

## 3. 接入现有批量服务

已有批量方法时，在配置类中注册一次即可。示例中的 [ChannelService](../../docking-example/dict-starter-example/src/main/java/example/dict/ChannelService.java) 提供 `Map<DictKey, String> loadLabels(final Set<DictKey> keys)`。

```java
@Bean
DictProvider businessDictProvider(final ChannelService service) {
    return service::loadLabels;
}
```

- 提供方收到当前响应内去重的只读业务键集合，可能包含多个业务类型。用 `key.type()` 与 `key.code()` 联合匹配，保留前导零。空码和系统键不会进入业务查询。
- 批量查询成功时只返回命中项。未知码直接省略，全部未命中返回 `Map.of()`。超时、查询不完整或同一键出现冲突时抛出异常。禁止以空结果掩盖故障。
- Starter 对非空业务子集只调用一次提供方。底层读取次数取决于应用的实现。复用已有缓存或数据库批量服务，应用负责更新、失效、租户与语言隔离。Starter 不创建连接，不跨请求缓存业务标签。

## 4. 在接口上启用

在已有 `@RestController` 的方法上标注。下例返回成功包装，直接返回单个 VO 或 `List<OrderVO>` 也可以。

```java
@GetMapping("/orders")
@DictTranslate
public WrapperResponse<List<OrderVO>> list() {
    return WrapperResponse.success(List.of(new OrderVO("01", "01")));
}
```

```json
{
  "code": "0",
  "message": "SUCCESS",
  "data": [
    {"status": "01", "statusLabel": "已支付", "channel": "01", "channelLabel": "小程序"}
  ]
}
```

仅展开一层成功包装的 `data`，成功码取自 `CommonApiError.SUCCESS`。失败包装、空响应、空列表、未标注方法、非 JSON、下载和流式输出直接通过。仅处理这一层的编码，复杂分页或嵌套对象可以显式调用 Core。

### 两种输出方式

| 用法 | 标签位置 | 注意事项 |
| --- | --- | --- |
| `@DictTranslate` | 默认 `PROPERTY`，写入 VO 已声明的 String 属性 | 支持 Jackson 和 Fastjson2。使用请求独占的可写 VO，避免修改共享缓存对象或持久化实体。空码或未知码清空旧标签，是否输出 null 由转换器决定。 |
| `@DictTranslate(output = DictOutput.APPEND)` | 标准 Jackson 实际输出的编码名后加 `Label`，或使用 `target` 指定最终 JSON 名 | 不修改 VO，在内存中额外构建本次响应树。已有同名键包括 null 均拒绝覆盖，接口文档需列出派生字段。 |

```java
@GetMapping("/orders/append")
@DictTranslate(output = DictOutput.APPEND)
public OrderCodes append() {
    return new OrderCodes("01", "01");
}
```

追加模式只处理可见且与原码一致的字段，忽略或被遮蔽的编码不会派生标签。Fastjson2、受限视图、动态过滤、无法确认实际转换器或无法保持自定义序列化规则时，请使用显式属性。显式属性的对外可见性仍需应用自行配置。

## 5. 配置与异常

默认扫描启动包及子包。枚举位于其他模块时显式指定所有需要的包，列表会覆盖默认范围。

```yaml
stronger:
  dict:
    enabled: true
    enum-packages:
      - example.dict
      - example.shared.enums
```

| 现象 | 处理方式 |
| --- | --- |
| 启动失败 | 检查 `@SystemDict` 是否标注在非空的 `DictEnum` 枚举上，类型须带 `sys.` 和非空后缀。类型名不能重复，同类型内编码唯一，编码和标签均不能空白。多个业务提供方用唯一的 `@Primary` 指定首选。 |
| 查询前映射错误 | 检查扫描包、编码 getter、标签类型及 setter。业务类型不能空白或使用 `sys.` 前缀，标签不能覆盖原码或重复指向同一目标。 |
| `DictLoadException` | 检查有效业务键是否有提供方、数据源是否异常、是否返回越界键或无效标签。整批加载失败时不回填、不自动重试。由应用异常处理器决定 HTTP 状态与响应格式。 |
| 同一编码未命中 | 已注册的系统类型只查本地，未知码不回源。业务类型由批量服务提供。检查类型及原始字符串，`"01"` 和 `"1"` 是不同编码。 |

应用可声明自己的 `DictResolver` 或 `DictResponseBodyAdvice`，默认的 `strongerDictResolver` 和 `dictResponseBodyAdvice` 分别按类型退让。自定义解析器可复用 `io.stronger.dict.config.DictRegistry.system()` 的只读索引，需保持系统、业务分流与故障契约。

移除方法注解即可关闭单个接口，`stronger.dict.enabled=false` 可关闭默认装配和扫描。退出前先为客户端依赖的标签准备业务填充逻辑，清理 Starter 专属注解与依赖。仍需手动解析时直接依赖 Dict Core。

## 6. 验证接入

在仓库根目录执行下列命令。示例使用内存数据，仅监听本机回环地址，不读写远程服务。

```bash
mvn -pl :stronger-microservices-cloud-dict-spring-boot-starter -am test
mvn -DskipTests install
mvn -f docking-example/dict-starter-example/pom.xml clean package
java -jar docking-example/dict-starter-example/target/dict-starter-example-1.4.2.jar
```

另开终端运行 `curl -s http://127.0.0.1:28086/orders`，确认第一行的标签与上例相同。再运行 [requests.http](../../docking-example/dict-starter-example/requests.http) 验证追加模式、未知渠道和模拟故障。用 Ctrl+C 停止，无需清理数据。
