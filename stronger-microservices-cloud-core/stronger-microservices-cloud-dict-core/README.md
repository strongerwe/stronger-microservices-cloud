# Dict Core 字典批量解析

订单状态和渠道都可能用 `"01"` 编码。将类型和编码放在一起查询，能分别得到“已支付”和“小程序”。在组装视图前一次提交整页的键，随后按原行取出标签，重复输出不会触发加载。

[运行 100 行订单示例](../../docking-example/README.md#字典批量解析) · [示例源码](../../docking-example/dict-core-example/src/main/java/example/dict/DictExample.java)

## 引入依赖

使用 JDK 25。先按[框架首页](../../README.md)安装并继承 Parent 或导入 BOM，再引入普通 Java 库。应用版本可以独立设置。运行时无需 Spring、数据库驱动或 Redis 客户端。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-dict-core</artifactId>
</dependency>
```

## 选择字典来源

| 变更方式 | 提供方 | 使用方式 |
| --- | --- | --- |
| 状态随程序发布，标签固定 | [EnumDictProvider](src/main/java/io/stronger/dict/EnumDictProvider.java) | 用 `sys.` 前缀显式注册枚举，直接传给解析器 |
| 运营在管理端维护，或标签随租户、语言变化 | 业务实现 [DictProvider](src/main/java/io/stronger/dict/DictProvider.java) | 仅提交业务键时直接传入实现 |
| 同一页包含两类字段 | [RoutingDictProvider](src/main/java/io/stronger/dict/RoutingDictProvider.java) | 先查本地系统字典，再一次提交全部业务键 |

### 1. 注册系统枚举

业务枚举实现 [DictEnum](src/main/java/io/stronger/dict/DictEnum.java)，由 `getCode()` 返回稳定的字符串编码，`getLabel()` 返回固定标签。可直接使用示例中的 [OrderStatus](../../docking-example/dict-core-example/src/main/java/example/dict/OrderStatus.java)。已持有常量时直接用 `OrderStatus.PAID.getLabel()` 即可。

以下片段使用 `io.stronger.dict` 下的类型和 `java.util` 集合。初始化时构建一次，后续各批复用。

```java
final var system = EnumDictProvider.builder()
        .register("sys.order_status", OrderStatus.class)
        .build();
final var systemOnly = new DictResolver(system);
```

系统类型以小写 `sys.` 开头，后缀不能全为空白。重复类型、同一类型重复编码、无常量的枚举、空或空白的编码和标签均在初始化时抛出 `IllegalArgumentException`。不同类型可以使用相同编码，同一类型允许不同编码具有相同标签。索引仅在注册时读取枚举值，更新系统字典需发布应用。

### 2. 提供业务数据

应用为当前数据范围提供批量查询逻辑。下面用内存数据演示。真实数据源可参考[按类型分组的实现](../../docking-example/dict-core-example/src/main/java/example/dict/BusinessDictProvider.java)。

```java
final var channels = Map.of(new DictKey("channel", "01"), "小程序",
        new DictKey("channel", "02"), "门店");
final DictProvider business = keys -> {
    final var hits = new HashMap<DictKey, String>();
    for (final var key : keys) {
        final var label = channels.get(key);
        if (label != null) {
            hits.put(key, label);
        }
    }
    return hits;
};
final var businessOnly = new DictResolver(business);
```

`load` 接收只读的去重集合。按需分组或分片，确认各组都查询完成后再省略未知键。分组失败或同键标签冲突时抛出 `DictLoadException`，有异常原因时保留它。一次提供方调用可以对应多次底层读取。

应用按租户、语言和版本分批，负责业务数据的连接、超时、刷新和并发安全。管理端新增、改名或删除最后一项后，提供方刷新完成即可在下一批生效。解析器不缓存业务结果，已返回的快照保持不变。

### 3. 合并一页中的两类字段

```java
final var resolver = new DictResolver(new RoutingDictProvider(system, business));
final var status = new DictKey("sys.order_status", "01");
final var channel = new DictKey("channel", "01");
final var labels = resolver.resolve(List.of(status, channel, status));

final var statusLabel = labels.get(status);    // 已支付
final var channelLabel = labels.get(channel);  // 小程序
```

整页查询时，先在循环中收集所有键，再在循环外调用一次 `resolve`。结果是只含命中项的不可变 `Map<DictKey, String>`。按原始行组装视图，保留原码和重复行。不要依赖映射的迭代顺序，也不要按标签反查编码。

## 缺失与失败

| 情况 | 行为 |
| --- | --- |
| 集合、键或类型为 `null`，类型为空白 | 在查询前抛出 `IllegalArgumentException`。同时缺少类型和编码时优先检查类型 |
| 编码为 `null` 或空白 | 跳过该项。无有效键时返回不可变空映射，不调用任何提供方 |
| 非空编码 | 精确匹配大小写、前导零和空格。`"0"` 有效，`"01"` 与 `"1"` 不同 |
| 已注册系统类型中找不到编码 | 不查业务源。结果省略该键，示例保留原码，标签为 `null` |
| 混合批含未注册的系统类型 | 在访问业务源前整批抛出 `DictLoadException` |
| 业务查询已完成但没有相应记录 | 省略该键。调用方可用原码区分未知码和未填项 |
| 超时、返回空引用、非法键或标签、业务返回系统键 | 整批抛出 `DictLoadException`，不重试，不返回部分结果。由业务决定是否仅显示原码 |

## 发布与退出

新增系统编码时先升级所有读取方，再启用新编码。撤销路由时，单独提取业务键交给业务提供方，系统字段暂时只显示原码。完整退出时移除解析调用、提供方和依赖，按已约定的空值策略保留响应字段。组件自身不持有连接、线程池或待清理的业务缓存。

## 本地验证

在仓库根目录执行 `mvn -pl :stronger-microservices-cloud-dict-core -am test`。测试使用内存提供方和测试范围的 JSON 库，覆盖注册冲突、按批查询、快照、并发、重复序列化和异常处理。
