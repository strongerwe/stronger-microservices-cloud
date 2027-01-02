# MyBatis 接入指南

分页和 [JSON 列表映射](#json-列表映射) 可独立引入。只需把列表读写到 VARCHAR 时，直接使用 `stronger-microservices-cloud-mybatis-json`。

订单列表用 `MybatisPlusPages.selectPage` 返回精确总数，导出用 `selectBatch` 逐批取行。两种入口都接受 [Pagination Core](../../stronger-microservices-cloud-core/stronger-microservices-cloud-pagination-core/README.md) 的 `PageRequest<Q>`，业务条件放在 `params`。Controller 和 Feign 可以继续只引用通用分页库。

[运行 H2 订单示例](../../docking-example/README.md#mybatis-plus-分页) · [适配器源码](stronger-microservices-cloud-mybatis-core/src/main/java/io/stronger/mybatis/pagination/MybatisPlusPages.java) · [订单仓储](../../docking-example/mybatis-core-example/src/main/java/example/mybatis/OrderRepository.java)

## MyBatis Starter

适用于 JDK 25、Spring Boot 3.5 和单数据源应用。继承 [Stronger Parent](../../pom.xml) 或导入[框架 BOM](../../stronger-microservices-cloud-dependencies/pom.xml) 后，在数据访问模块添加以下依赖。保留应用的数据库驱动、数据源、事务和 Mapper 扫描配置。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-mybatis-spring-boot-starter</artifactId>
</dependency>
```

Starter 包含 MyBatis Core、自动配置、官方 `mybatis-plus-spring-boot3-starter` 与 `mybatis-plus-jsqlparser`。框架管理 MyBatis-Plus 3.5.17 和 MyBatis 3.5.19。接入后沿用 `mybatis-plus.*`，由官方创建 `SqlSessionFactory`。应用无需手工创建默认分页插件。需要按列映射列表时，另加 [MyBatis JSON](#json-列表映射)。

### 第一次查询

在已有仓储中使用示例的 [OrderMapper](../../docking-example/mybatis-starter-example/src/main/java/example/starter/OrderMapper.java) 与 [Order](../../docking-example/mybatis-starter-example/src/main/java/example/starter/Order.java)。`scopeId` 取自服务端授权结果，`01` 是业务状态原码。按订单号降序查询第二页。

```java
final var request = new PageRequest<>(2L, 2, null, null, "01");
final PageResult<Order> page = MybatisPlusPages.selectPage(
        request, PagePolicy.byUniqueKey("id"), Map.of("id", "id"),
        (p, status) -> mapper.selectPage(p, new QueryWrapper<Order>()
                .eq("scope_id", scopeId).eq("status", status)));
```

改用[自定义 XML](../../docking-example/mybatis-starter-example/src/main/resources/example/starter/OrderMapper.xml) 时，将最后一个参数换为 `(p, status) -> mapper.pageByScope(p, scopeId, status)`。保留范围和状态条件，分页插件负责排序和限行。完整调用见[启动类](../../docking-example/mybatis-starter-example/src/main/java/example/starter/MybatisStarterExample.java)。

从仓库根目录验证。示例自带 H2 驱动，在内存中写入七笔模拟订单，关闭上下文后释放数据。构建使用 `-am` 以便联合测试复用原 JSON 示例。

```bash
mvn clean install
mvn -f docking-example/pom.xml -pl mybatis-starter-example -am clean verify
java -jar docking-example/mybatis-starter-example/target/mybatis-starter-example-1.4.2.jar
```

范围 1 内有五笔匹配订单。BaseMapper 和 XML 各打印一次 `total=5, items=[103, 102]`。每条路径一次计数、一次取行。实际数据库使用的方言和查询性能需在目标环境复核。

### 方言与关闭方式

默认开启，省略方言时由 MyBatis-Plus 在执行分页时识别。使用单一 MySQL 数据源时可显式指定。

```yaml
stronger:
  mybatis:
    enabled: true
    pagination:
      db-type: mysql
```

- `stronger.mybatis.pagination.db-type` 只影响 Starter 创建的分页实例。使用合法的 `DbType` 枚举值，如 `mysql`、`h2`。宿主分页保留自身方言。
- `stronger.mybatis.enabled=false` 关闭 Stronger 的默认分页、方言绑定和启动校验，保留官方自动配置及宿主插件。仍要分页时，请先备好宿主链。没有分页插件时，数据库可能取回全部匹配行，适配器只能在取行后发现部分异常。

### 插件接管与冲突处理

| 应用配置 | 处理方式 |
| --- | --- |
| 没有分页或完整链 | 提供一个 `PaginationInnerInterceptor`，交给官方收集。租户、权限等范围插件请显式声明较早的顺序，例如在其 Bean 方法添加 `@Order(10)` |
| 已声明分页 Bean | 使用具体返回类型 `PaginationInnerInterceptor`。沿用原实例，确保 `maxLimit=100L`、`overflow=false` |
| 已声明 `MybatisPlusInterceptor` | 保留完整链。宿主负责将所有独立内插件装入链，唯一的分页插件必须在末尾 |
| 多个数据源、手工工厂或需要其他页长策略 | 设置 `stronger.mybatis.enabled=false` 并自行管理。多个数据源中设置 `@Primary` 仍会触发单源限制 |
| 没有数据源 | Stronger 不创建数据源或分页插件。官方 JDBC 自动配置仍可能要求提供驱动或连接信息 |

启动时检查会话工厂实际安装的链。遇到缺链、重复、遗漏、错序或分页参数冲突，按错误提示修正宿主声明。若缺少解析器，检查 `mvn dependency:tree -Dscope=runtime` 并恢复 `mybatis-plus-jsqlparser`、`mybatis-plus-jsqlparser-common` 和 `jsqlparser`。Starter 不改变宿主主键、时间填充或逻辑删除规则。

仅引用 `stronger-microservices-cloud-domain` 可读取基础实体映射注解，无需数据源。需要访问数据库的模块须显式添加数据访问依赖与驱动。Starter 和 domain 可分别引入。

移除 Starter 前，先显式声明仍需的官方集成、解析器、独立 Core 和字段映射库，恢复宿主插件链。复查计数与取行的权限条件和分页结果，再移除 Starter 并干净构建。

## 1. 单独接入 MyBatis Core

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

## 2. 为独立 Core 配置分页插件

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

单独使用 Core 时，恢复原仓储实现并移除适配调用与不再使用的依赖即可退出。对外分页模型可以保留，已有插件和业务表不用调整。

## JSON 列表映射

订单的 `tags` 和 `reviewer_ids` 都是可空的 VARCHAR。前者保存字符串数组，后者保存 64 位整数数组。按列指定处理器，避免两个 `List` 使用同一套转换规则。

### 添加依赖

使用 JDK 25，继承 [Parent](../../pom.xml) 或导入 [BOM](../../stronger-microservices-cloud-dependencies/pom.xml)。在声明 Mapper 的模块添加以下依赖。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-mybatis-json</artifactId>
</dependency>
```

此 JAR 直接依赖 MyBatis 和 Jackson 2 的 `jackson-core`。框架默认管理 MyBatis 3.5.19 和 jackson-core 2.19.4。接入前后用 `mvn help:effective-pom` 与 `mvn dependency:tree -Dscope=runtime` 核对应用的实际版本，特别是此前间接引入 MyBatis 的项目。应用负责数据源、驱动与事务。只做列表映射时，无需额外引入分页适配库、MyBatis-Plus、Spring 或 Jackson Databind。

| 列与 Java 属性 | 处理器 | 读写示例 |
| --- | --- | --- |
| `tags` → `List<String> tags` | [StringListJsonTypeHandler](stronger-microservices-cloud-mybatis-json/src/main/java/io/stronger/mybatis/json/StringListJsonTypeHandler.java) | `["01","a,b","01",""]` 仍有 4 项，保留重复值与尾空串 |
| `reviewer_ids` → `List<Long> reviewerIds` | [LongListJsonTypeHandler](stronger-microservices-cloud-mybatis-json/src/main/java/io/stronger/mybatis/json/LongListJsonTypeHandler.java) | `[7]` 读为 `List.of(7L)`，写回数字不加引号 |

### MyBatis-Plus 字段注解

在已有实体上开启 `autoResultMap`，为两个字段分别指定处理器。下面省略主键和其他属性，完整实体见 [OrderRow](../../docking-example/mybatis-json-example/src/main/java/example/json/OrderRow.java)。

```java
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.stronger.mybatis.json.LongListJsonTypeHandler;
import io.stronger.mybatis.json.StringListJsonTypeHandler;
import java.util.List;

@TableName(value = "demo_order", autoResultMap = true)
public class OrderRow {
    @TableField(value = "tags", typeHandler = StringListJsonTypeHandler.class)
    public List<String> tags;

    @TableField(value = "reviewer_ids", typeHandler = LongListJsonTypeHandler.class)
    public List<Long> reviewerIds;
}
```

BaseMapper 使用实体映射。普通文本列里的 `[7]` 仍是字符串。保留已有业务处理器，避免把 `io.stronger.mybatis.json` 加入全局处理器包扫描。引入 JAR 不会自动注册全局 List 映射。

### 普通 MyBatis 和自定义 XML

自定义查询要引用 `resultMap`，写入时在每个参数占位符声明处理器。以下是 [OrderMapper.xml](../../docking-example/mybatis-json-example/src/main/resources/example/json/OrderMapper.xml) 的两列简化版。普通 MyBatis 可使用无注解的同名 JavaBean，只需保留对应属性、主键和范围字段。

```xml
<resultMap id="orderRow" type="example.json.OrderRow">
    <id column="id" property="id"/>
    <result column="scope_id" property="scopeId"/>
    <result column="tags" property="tags" jdbcType="VARCHAR"
            typeHandler="io.stronger.mybatis.json.StringListJsonTypeHandler"/>
    <result column="reviewer_ids" property="reviewerIds" jdbcType="VARCHAR"
            typeHandler="io.stronger.mybatis.json.LongListJsonTypeHandler"/>
</resultMap>

<select id="find" resultMap="orderRow">
    SELECT id, scope_id, tags, reviewer_ids FROM demo_order
    WHERE id = #{id} AND scope_id = #{scopeId}
</select>

<update id="replaceLists">
    UPDATE demo_order
    SET tags = #{tags,jdbcType=VARCHAR,typeHandler=io.stronger.mybatis.json.StringListJsonTypeHandler},
        reviewer_ids = #{reviewerIds,jdbcType=VARCHAR,typeHandler=io.stronger.mybatis.json.LongListJsonTypeHandler}
    WHERE id = #{id} AND scope_id = #{scopeId}
</update>
```

以[示例 Mapper](../../docking-example/mybatis-json-example/src/main/java/example/json/OrderMapper.java) 为例，`find` 的两个参数用 `@Param("id")` 和 `@Param("scopeId")` 命名。使用服务端确定的范围，在已有事务中改写示例订单。

```java
final var row = mapper.find(100L, 1L);
row.tags = List.of("01", "a,b", "01", "");
row.reviewerIds = List.of(7L);
mapper.replaceLists(row);
```

### 空值、失败和退出

| 操作 | 结果 |
| --- | --- |
| 在上面的更新语句中传入 `null` | 显式绑定 VARCHAR 空值，数据库存储 SQL NULL，读取返回 null |
| 传入 `List.of()` | 存储非空文本 `[]`，读取返回空列表 |
| 部分更新时从 SET 中省略该列 | 保留原列值。检查应用的字段更新策略，忽略 null 的策略不会清空列 |
| 读取空白文本、文本 `null`、嵌套或混合数组、额外根值 | 映射失败，无部分结果或自动重试 |
| 向长整数列传入 `["7"]`、`[7.0]`、`[1e3]`、越界整数或含非 Long 的 Java 列表 | 转换失败。两种列表都拒绝空元素，绑定失败的语句不会执行 |

错误标明读写方向、目标类型和列名或 JDBC 序号。JDBC 序号从 1 开始，数组下标从 0 开始。例如 `[7,"8"]` 的第二项出错会指向下标 1。检查 MyBatis 包装异常中的受控消息。组件不输出原始列值，应用应另外检查 JDBC 参数跟踪和 SQL 日志。事务回滚由调用方负责。

接入前抽查列宽和既有内容。处理器只接受单个 JSON 数组，不猜测分隔符格式。退出时先保留原始列文本，用业务实现验证每一列能读出原值并写回等价数组。依次替换字段注解、XML 读写引用，再移除依赖并干净构建。合法数据无需迁移。

### 验证读写

按[独立示例](../../docking-example/README.md#mybatis-json-列表映射)运行 H2 内存库。示例先写回订单 100 的审核人编号，再用两条路径分别查 100 行。在[分页测试](../../docking-example/mybatis-json-example/src/test/java/example/json/OrderPageTest.java)中，每条路径各执行计数、取行和批量加载 5 个状态码一次。响应转换和重复序列化不增加查询。列宽、原生 JSON 类型和驱动行为需在业务数据库单独确认。
