# Pagination Core 接入指南

订单列表与导出可共用一套筛选条件、页长和排序规则。列表返回精确总数，导出按批读取。Pagination Core 只依赖 JDK 25，按服务端规则校验请求并描述取数范围。数据读取、权限、列映射和资源释放由应用负责。

[运行示例](../../docking-example/README.md#分页与排序) · [订单查询](../../docking-example/pagination-core-example/src/main/java/example/pagination/PaginationExample.java) · [内存仓储](../../docking-example/pagination-core-example/src/main/java/example/pagination/OrderRepository.java) · [Excel 导出](../../docking-example/pagination-core-example/src/main/java/example/pagination/OrderExport.java)

## 1. 引入依赖

从源码使用时先在仓库根目录执行 `mvn clean install`。业务项目继承 [Stronger Parent](../../pom.xml) 或导入[框架 BOM](../../stronger-microservices-cloud-dependencies/pom.xml) 后添加以下依赖。无需 Spring 容器、配置项或数据库插件。移除调用与依赖即可退出。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-pagination-core</artifactId>
</dependency>
```

仅使用分页时直接调用即可。下面的片段可放入普通 Java 方法中。

```java
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import io.stronger.pagination.sort.Direction;
import java.util.List;
```

```java
final var policy = PagePolicy.byUniqueKey("id")
        .allowSort("createdAt")
        .defaultSort("createdAt", Direction.DESC);
final var request = new PageRequest<Void>(2L, 2, null, null, null);
final var spec = policy.resolve(request);

// 假设仓储按 createdAt、id 倒序排序，跳过 2 条，再取 2 条。
final var page = PageResult.of(spec, 5L, List.of(103, 102));
final var view = page.map(id -> "订单 " + id);
```

`view.items()` 为 `[订单 103, 订单 102]`，总数 5、总页数 3，`hasNext()` 为 `true`。应用应将规则定义为可复用的常量，每次查询只解析本次请求。

## 2. 传入查询条件

在 Controller 或 Feign 接口中声明完整类型 `PageRequest<OrderQuery>`，让应用的 JSON 绑定器按业务 DTO 解析 `params`。例如以下请求筛选已支付订单。

```json
{
  "pageNo": 2,
  "pageSize": 2,
  "sortBy": "createdAt",
  "direction": "DESC",
  "params": {"status": "01"}
}
```

| 字段 | 缺省时 | 显式传入时 |
| --- | --- | --- |
| `pageNo` | 1 | 正长整数，偏移量不得超出 `long` |
| `pageSize` | 10 | 1 至 100。0、负数和超限值直接拒绝 |
| `sortBy`、`direction` | 两者都省略时采用策略的默认排序 | 成对提供单个已登记的逻辑键和 `ASC` 或 `DESC`，区分大小写 |
| `params` | `null` | 分页策略保留原始对象，必填条件和权限由应用处理 |

在业务方法内先解析请求，再分别传递条件和分页规格。以下 `repository` 与 `OrderView` 由应用提供。

```java
final var spec = policy.resolve(request);
final var page = repository.findPage(request.params(), spec);
return page.map(OrderView::from);
```

仓储使用相同的授权范围和筛选条件计数、取行。按 `spec.orders()` 顺序将逻辑键映射到固定的比较器或列，先排序再跳过 `spec.offset()` 条，最多取 `spec.pageSize()` 条。拒绝未映射的键，避免直接拼接客户端输入。Core 不改写 SQL。

## 3. 核对排序与结果

`byUniqueKey("id")` 自动允许按编号排序，初始顺序为编号降序。`allowSort` 和 `defaultSort` 都返回新策略。主排序字段与唯一键不同时会追加同方向的唯一键。应用要保证它在当前结果集中非空且唯一。

以创建时间相同的五笔订单为例，默认比较 `createdAt DESC, id DESC`。每页取两条，预期如下。

| 请求页 | 编号 | 总数 | 总页数 | 还有下一页 |
| --- | --- | --- | --- | --- |
| 1 | 105、104 | 5 | 3 | 是 |
| 2 | 103、102 | 5 | 3 | 是 |
| 3 | 101 | 5 | 3 | 否 |
| 4 | 空列表 | 5 | 3 | 否 |

固定数据集上的同值顺序可复现。若第一页读完后插入编号 106，第二页可能变成 104、103。需要一致视图时由应用固定数据范围或使用适合的快照策略。限制页长也无法消除深分页成本。

用 `PageResult.of(spec, total, rows)` 组装结果。默认 JSON 只包含 `pageNo`、`pageSize`、`total` 和 `items`。总数为零时 `totalPages()` 为 0。行列表为只读浅拷贝，元素由应用管理。`map` 按顺序一对一转换，不在转换中筛掉记录。

| 异常 | 处理建议 |
| --- | --- |
| `io.stronger.pagination.exception.InvalidPageRequestException` | 通过 `field()` 指出需修正的字段。它继承 `IllegalArgumentException`，只将该子类映射为调用方的分页请求错误。 |
| 配置或结果抛出普通 `IllegalArgumentException` | 检查默认键、页长、空行和计数条件。当前页必须恰有 `min(pageSize, max(0, total - offset))` 行。并发变化也可能造成条数不符。 |
| 映射函数抛错 | 立即停止并传出原异常。映射函数返回 `null` 也会失败。 |

## 4. 按页查字典与批量导出

[字典示例](../../docking-example/pagination-core-example/src/main/java/example/pagination/PaginationExample.java) 先收集 `page.items()` 的状态码和渠道码，用 `DictResolver.resolve` 一次取回标签，再用 `page.map` 组装视图。序列化无需再次访问提供方。业务项目使用时显式添加 [Dict Core](../stronger-microservices-cloud-dict-core/README.md)。

[导出示例](../../docking-example/pagination-core-example/src/main/java/example/pagination/OrderExport.java) 用 [Excel Core](../stronger-microservices-cloud-excel-core/README.md) 消费迭代器。无总数时只按 `PageSpec` 取行，不构造 `PageResult`。固定筛选和排序，每批增加页码，遇到短批即停。4 条记录每批 2 条时会再读取一个空批。应用负责总量上限，并在数据源和输出流都关闭成功后才发布文件。

## 5. 验证接入

在仓库根目录执行以下命令。独立示例依赖本地已安装的框架版本。

```bash
mvn -pl :stronger-microservices-cloud-pagination-core -am test
mvn -f docking-example/pom.xml -pl pagination-core-example -am verify
```

[消费测试](../../docking-example/pagination-core-example/src/test/java/example/pagination/PaginationExampleTest.java) 检查 100 行、5 个不同键只加载一批，并核对四字段分页 JSON。[导出测试](../../docking-example/pagination-core-example/src/test/java/example/pagination/OrderExportTest.java) 回读订单并模拟第二页取数失败与数据源关闭失败。两种失败均不发布文件。
