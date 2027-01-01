# MyBatis Core 分页接入指南

订单列表用 `MybatisPlusPages.selectPage` 返回精确总数，导出用 `selectBatch` 逐批取行。两种入口都接受 [Pagination Core](../../stronger-microservices-cloud-core/stronger-microservices-cloud-pagination-core/README.md) 的 `PageRequest<Q>`，业务条件放在 `params`。Controller 和 Feign 可以继续只引用通用分页库。

[运行 H2 订单示例](../../docking-example/README.md#mybatis-plus-分页) · [适配器源码](stronger-microservices-cloud-mybatis-core/src/main/java/io/stronger/mybatis/pagination/MybatisPlusPages.java) · [订单仓储](../../docking-example/mybatis-core-example/src/main/java/example/mybatis/OrderRepository.java)

## 1. 为已有应用添加依赖

使用 JDK 25，继承 [Stronger Parent](../../pom.xml) 或导入 [BOM](../../stronger-microservices-cloud-dependencies/pom.xml)。已有 MyBatis-Plus 应用保留自己的数据源、事务、Mapper 扫描和日志实现。下面第二项仅在应用尚未引入分页插件时添加。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-mybatis-core</artifactId>
</dependency>
<dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-jsqlparser</artifactId>
</dependency>
```

BOM 将 `mybatis-plus-extension`、`mybatis-plus-jsqlparser` 和 `mybatis-plus-spring-boot3-starter` 对齐至 3.5.17。适配 JAR 只直接引入分页库及 extension。Spring Boot 3 应用可沿用已有的 MyBatis-Plus Boot 3 Starter。独立 Java 程序还要提供 JDBC 驱动和 SLF4J 日志实现，可参考[示例 POM](../../docking-example/mybatis-core-example/pom.xml)。

## 2. 在宿主配置一次分页插件

先检查现有 `MybatisPlusInterceptor`。已注册分页插件时核对配置和顺序即可。下例适用于单一 MySQL 数据源，将其放在已有租户、权限等 SQL 改写插件之后。示例中 `chain` 为应用现有的拦截器。

```java
final var pagination = new PaginationInnerInterceptor(DbType.MYSQL);
pagination.setOverflow(false);
pagination.setMaxLimit(100L);
chain.addInnerInterceptor(pagination);
```

适配库没有自动装配或启用开关。方言应与实际数据库一致。[示例配置](../../docking-example/mybatis-core-example/src/main/java/example/mybatis/OrderDatabase.java) 使用 H2，先由服务端限定订单可见范围，再执行分页。单独引入 JAR 无法证明插件生效，接入时要用超过一页的数据验证执行的 SQL。

## 3. 让标准 Mapper 和 XML 共用规则

在仓储中引入 `io.stronger.mybatis.pagination.MybatisPlusPages`、`io.stronger.pagination` 下的请求、策略、结果类型和 `io.stronger.pagination.sort.Direction`。下面使用示例的 [Order](../../docking-example/mybatis-core-example/src/main/java/example/mybatis/Order.java)、[OrderQuery](../../docking-example/mybatis-core-example/src/main/java/example/mybatis/OrderQuery.java) 和 [OrderMapper](../../docking-example/mybatis-core-example/src/main/java/example/mybatis/OrderMapper.java)，`mapper` 是当前会话的 Mapper。

```java
private static final PagePolicy ORDERS = PagePolicy.byUniqueKey("id")
        .allowSort("createdAt", "amount")
        .defaultSort("createdAt", Direction.DESC);
private static final Map<String, String> COLUMNS = Map.of(
        "createdAt", "create_time", "id", "id", "amount", "amount");
```

客户端只能选择一个已登记的逻辑键和成对的 `ASC` 或 `DESC`。每个实际使用的键都需要服务端预置的列，包括追加的唯一键。禁止从请求拼接列名或把请求参数直接作为映射表。唯一键能固定同值记录的顺序，跨页期间新增和删除数据仍会影响结果。

### 标准 BaseMapper

```java
PageResult<Order> standard(final PageRequest<OrderQuery> request) {
    return MybatisPlusPages.selectPage(request, ORDERS, COLUMNS, (page, query) -> {
        final var wrapper = new QueryWrapper<Order>();
        if (query != null) {
            wrapper.eq(query.status() != null, "status", query.status())
                    .le(query.maxId() != null, "id", query.maxId());
        }
        return mapper.selectPage(page, wrapper);
    });
}
```

### 自定义 XML

```java
PageResult<Order> xml(final PageRequest<OrderQuery> request) {
    return MybatisPlusPages.selectPage(request, ORDERS, COLUMNS, mapper::selectOrderPage);
}
```

Mapper 的对应方法声明如下。

```java
IPage<Order> selectOrderPage(
        final IPage<Order> page, @Param("params") final OrderQuery params);
```

[查询 XML](../../docking-example/mybatis-core-example/src/main/resources/example/mybatis/OrderMapper.xml) 通过 `#{params.status}` 等参数绑定值，先判断 `params != null`。两种入口都只写业务筛选条件，取行排序和分页由插件执行。应用即使允许空业务条件，也要独立施加权限范围。

### 核对返回值

```java
final var request = new PageRequest<>(2L, 2, null, null, new OrderQuery("01", null));
final var ids = xml(request).map(Order::id);
```

在示例数据上，两种查询都执行一次计数和一次取行。按 `create_time DESC, id DESC` 排序的结果为 `PageResult[pageNo=2, pageSize=2, total=5, items=[103, 102]]`。第 4 页只计数，保留总数 5 和第 4 页，行列表为空。

订单带多条明细时，先按可见订单分页，再用本页编号批量加载可见明细。参考 `OrderRepository.withItems`。订单 103 有两条明细，仍只占一个分页位置。复杂查询可在回调内调用 `page.setCountId(...)` 指定独立计数语句，计数和取行仍须使用同样的筛选与权限范围。

## 4. 分批导出

```java
List<Order> batch(final PageRequest<OrderQuery> request) {
    return MybatisPlusPages.selectBatch(request, ORDERS, COLUMNS, mapper::selectOrderPage);
}
```

每次只返回当前批的只读列表，跳过计数。调用方保持筛选条件不变，从第 1 页开始推进，行数小于页长时结束。[导出示例](../../docking-example/mybatis-core-example/src/main/java/example/mybatis/OrderExport.java) 每批 2 行，限定编号不超过 104，依次取得 2、2、0 行。工作簿写入、流和会话关闭全部成功后才移动暂存文件。应用负责总量上限、读取一致性及资源释放。

## 5. 异常与退出

| 现象 | 检查位置 |
| --- | --- |
| `InvalidPageRequestException` | 用 `field()` 定位非法页码、页长或排序，查询尚未执行 |
| 缺少映射的 `IllegalArgumentException` | 检查当前排序键与唯一键对应的服务端列 |
| `IllegalStateException` 提示分页参数改变 | 核对插件是否回首页、截断页长或回调改变了计数模式 |
| 结果行数与总数不符、批次超量 | 检查分页插件、联接、权限、并发写入和计数条件。结果校验无法识别所有漏配，例如总行数恰好不足一批时 |
| Mapper 抛出异常 | 适配层原样传播，不自动重试。导出时保留异常原因并丢弃未完成文件 |

只需恢复原仓储实现、移除适配调用和不再使用的依赖即可退出。对外分页模型可以保留，已有插件和业务表不用调整。
