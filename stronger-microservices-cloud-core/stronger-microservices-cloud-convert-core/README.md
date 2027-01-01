# Convert Core 接入指南

订单表有 `id`、`scopeId`、`status`、`createTime` 和 `amount`，对外只返回 `orderId`、`status` 和 `amount`。在应用层声明一次字段映射，详情、列表和分页就能共用它。完整代码见[订单示例](../../docking-example/convert-core-example)。

## 1. 在声明转换器的模块启用处理器

使用 JDK 25。先按[根目录说明](../../README.md)安装框架。业务项目可以继承 Stronger Parent，也可以沿用自己的父工程，在 `dependencyManagement` 中导入框架 BOM。两种方式都保留自己的业务版本。

仅导入 BOM 时使用以下配置。继承 Stronger Parent 的项目可以跳过这段。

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

在业务模块合并下面的依赖和编译配置。已有 `annotationProcessorPaths` 时追加一个 `path`，保留现有处理器。若之前依靠类路径发现其他处理器，也要将它们列入路径。

```xml
<dependencies>
    <dependency>
        <groupId>io.stronger</groupId>
        <artifactId>stronger-microservices-cloud-convert-core</artifactId>
    </dependency>
</dependencies>
<build>
    <plugins>
        <plugin>
            <artifactId>maven-compiler-plugin</artifactId>
            <version>3.14.1</version>
            <configuration>
                <release>25</release>
                <annotationProcessorPaths>
                    <path>
                        <groupId>org.mapstruct</groupId>
                        <artifactId>mapstruct-processor</artifactId>
                    </path>
                </annotationProcessorPaths>
            </configuration>
        </plugin>
    </plugins>
</build>
```

[继承 Parent 的示例 POM](../../docking-example/convert-core-example/pom.xml) 省略了由父工程管理的编译插件版本和 Java 版本。BOM 管理 `mapstruct` 和 `mapstruct-processor` 的版本，当前均为 `1.6.3`。注解库由 Convert Core 传递引入，处理器只放在编译路径。公共库没有 Spring、MyBatis、分页或字典依赖。

## 2. 定义响应和读取映射

[订单实体](../../docking-example/convert-core-example/src/main/java/example/order/domain/Order.java)保留在持久层。为 API 单独声明[响应](../../docking-example/convert-core-example/src/main/java/example/order/api/OrderResponse.java)，嵌套字段也使用 API 类型。仓储负责查询和权限过滤，应用层的 [OrderConvert](../../docking-example/convert-core-example/src/main/java/example/order/convert/OrderConvert.java) 同时引用两类对象。

```java
public record OrderResponse(Long orderId, String status, BigDecimal amount) {}
```

```java
import example.order.api.OrderResponse;
import example.order.domain.Order;
import io.stronger.convert.StrongerConvertConfig;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(config = StrongerConvertConfig.class)
public interface OrderConvert {
    @Mapping(target = "orderId", source = "id")
    OrderResponse toResponse(final Order order);

    List<OrderResponse> toResponses(final List<Order> orders);
}
```

普通 Java 使用 `org.mapstruct.factory.Mappers`。示例另行引入 [Pagination Core](../stronger-microservices-cloud-pagination-core/README.md)，下方 `page` 是已查询到的 `PageResult<Order>`。

```java
final var converter = Mappers.getMapper(OrderConvert.class);
final var detail = converter.toResponse(order);
final var list = converter.toResponses(orders);
final var result = page.map(converter::toResponse);
```

订单 103 的详情输出为 `{"orderId":103,"status":"01","amount":30.00}`。单行或列表传入 `null` 都得到 `null`，空列表得到空列表。分页保留页码、页长、总数、行序和列表只读约束，空页不执行转换，某行失败会立即抛出原异常。

Spring 应用可将接口注解改成 `@Mapper(config = StrongerConvertConfig.class, componentModel = "spring")`，让组件扫描覆盖接口所在包，再通过构造器注入 `OrderConvert`。这时由容器管理实例。见 [Spring 注入测试](../../docking-example/convert-core-example/src/test/java/example/order/SpringOrderConvertTest.java)。Convert Core 不注册 Bean。

**字段审查**　[共享配置](src/main/java/io/stronger/convert/StrongerConvertConfig.java)会让普通映射遗漏目标字段时编译失败。例如新增无来源的 `displayText` 后，需要提供来源、计算规则或明确忽略该字段。只给实体加列不会扩展已定义的响应。若两侧同时增加同名字段，MapStruct 可能自动赋值，建议像[详情测试](../../docking-example/convert-core-example/src/test/java/example/order/OrderConvertTest.java)一样断言完整 JSON 字段集合。

## 3. 独立限制新增与局部更新

新增和修改使用独立请求。下面的 [OrderWriteConvert](../../docking-example/convert-core-example/src/main/java/example/order/convert/OrderWriteConvert.java) 只允许提交 `note`。主键、可见范围、删除标记及审计时间由服务端维护。应用先校验请求和权限，再调用转换器并负责持久化。

```java
@Mapper(config = StrongerConvertConfig.class)
public interface OrderWriteConvert {
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "note", source = "note")
    EditableOrder create(final CreateOrderRequest request);

    @BeanMapping(ignoreByDefault = true,
            nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "note", source = "note")
    void patch(final OrderPatchRequest request, @MappingTarget final EditableOrder target);
}
```

`ignoreByDefault` 仅作用于对应方法，未列出的目标字段不会写入，也不会触发遗漏告警。更新传入已加载的[可变订单](../../docking-example/convert-core-example/src/main/java/example/order/domain/EditableOrder.java)。缺省或 `null` 保留原备注，空字符串会覆盖原备注。显式清空需另行约定。不可变的订单 record 仅用于读取。

## 4. 按页补充字典标签

需要标签的接口可另行引入 [Dict Core](../stronger-microservices-cloud-dict-core/README.md)。应用在映射前整页调用一次 `DictResolver.resolve`，由解析器去重。完整示例中的转换接口另声明 `LabeledOrderResponse withLabel(final OrderResponse response, final String statusLabel)`。

```java
final var keys = page.items().stream().map(order -> new DictKey("status", order.status())).toList();
final var labels = resolver.resolve(keys);
return page.map(order -> converter.withLabel(converter.toResponse(order),
        labels.get(new DictKey("status", order.status()))));
```

[带标签的响应](../../docking-example/convert-core-example/src/main/java/example/order/api/LabeledOrderResponse.java)保留原码，未知码的标签为 `null`。字典读取失败按 Dict Core 的异常路径交给调用方处理。普通响应仍为三个字段。行转换、序列化均不发起外部查询。

## 5. 验证、排查和退出

从仓库根目录按[示例命令](../../docking-example/README.md#实体与响应转换)运行。接入自己的应用时，在声明转换器的模块执行以下命令。

```bash
mvn clean verify
mvn help:effective-pom
mvn dependency:tree -Dscope=runtime
```

- 在 `target/generated-sources/annotations` 下确认生成了 `OrderConvertImpl.java`，实际获取实例并调用一次。运行时依赖应含 `mapstruct`，不含 `mapstruct-processor`。
- 遇到 `Cannot find implementation for ...OrderConvert`，先清理旧产物，再核对有效 POM 中的处理器路径和 IDE 的注解处理设置。缺少处理器时，单独编译接口仍可能成功。
- 遇到 `Unmapped target property`，按诊断中的字段名检查响应声明和映射规则。避免全局关闭目标字段检查。
- 切换为手写映射时保留 API 类型和 `PageResult.map`，把单行实现替换为 `new OrderResponse(order.id(), order.status(), order.amount())`，继续处理空引用与列表。确认模块内没有其他转换器后，移除专用依赖和 MapStruct 处理器，保留其他处理器。干净构建并对比详情、列表、分页 JSON 和运行时依赖树。
