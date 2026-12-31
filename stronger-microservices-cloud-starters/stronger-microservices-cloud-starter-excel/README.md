# Excel Starter 接入指南

一份订单 JavaBean 可以生成空模板、导出数据和分批读回原码。批处理任务只需注入 [StrongerExcel](./stronger-microservices-cloud-excel-autoconfigure/src/main/java/io/stronger/excel/spring/StrongerExcel.java)。Servlet MVC 控制器还可注入 [ExcelDownloads](./stronger-microservices-cloud-excel-autoconfigure/src/main/java/io/stronger/excel/spring/web/ExcelDownloads.java) 发送附件。

[运行订单示例](../../docking-example/README.md#excel-starter) · [完整 JavaBean](../../docking-example/excel-starter-example/src/main/java/example/excelstarter/OrderRow.java) · [控制器](../../docking-example/excel-starter-example/src/main/java/example/excelstarter/OrderController.java) · [HTTP 请求](../../docking-example/excel-starter-example/requests.http)

## 1. 引入依赖

使用 JDK 25、Maven 和 Spring Boot 3.5.11。从源码接入可在仓库根目录执行 `mvn -DskipTests clean install`。应用可以继承 [Stronger Parent](../../pom.xml) 或在自己的 POM 中导入 [Stronger BOM](../../stronger-microservices-cloud-dependencies/pom.xml)，保留自身业务版本。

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

在 `dependencies` 中添加以下依赖。Starter 已包含 [Excel Dict](../../stronger-microservices-cloud-core/stronger-microservices-cloud-excel-dict/README.md)、[Excel Core](../../stronger-microservices-cloud-core/stronger-microservices-cloud-excel-core/README.md) 和 Dict Core。普通读写无需 Web 容器、Dict Starter、数据库或 Redis。需要 HTTP 下载时由应用引入 `spring-boot-starter-web`。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-excel-spring-boot-starter</artifactId>
</dependency>
```

## 2. 先验证文本原样往返

在应用包中创建 `CodeRow.java`。公开 JavaBean 需要公开无参构造和类型一致的公开 getter、setter。

```java
import io.stronger.excel.spring.annotation.ExcelColumn;
import io.stronger.excel.spring.annotation.ExcelSheet;

@ExcelSheet("编码表")
public class CodeRow {
    @ExcelColumn(value = "编码", order = 1)
    private String code;

    public String getCode() {
        return code;
    }

    public void setCode(final String code) {
        this.code = code;
    }
}
```

在 Spring 管理的服务中注入 `io.stronger.excel.spring.StrongerExcel`，用下面的方法检查前导零。内存流仅用于这一行示例。预期打印 `001` 并返回 `1`。

```java
int roundTrip(final StrongerExcel excel) {
    final var row = new CodeRow();
    row.setCode("001");
    final var output = new java.io.ByteArrayOutputStream();
    excel.write(output, CodeRow.class, java.util.List.of(row).iterator());
    final var input = new java.io.ByteArrayInputStream(output.toByteArray());
    final var report = excel.read(input, CodeRow.class, (value, number) -> null,
            batch -> System.out.println(batch.rows().getFirst().value().getCode()));
    return report.acknowledgedRows();
}
```

## 3. 用同一份订单声明生成模板和数据

三个注解和 `ExcelDictMode` 都在 `io.stronger.excel.spring.annotation` 包中。[订单模型](../../docking-example/excel-starter-example/src/main/java/example/excelstarter/OrderRow.java) 使用 `@ExcelSheet("订单")`，四个字段展开成五列。下面是类内字段，模式常量使用静态导入。

```java
@ExcelColumn(value = "订单号", order = 1)
private String orderNo;

@ExcelColumn(value = "渠道", order = 2)
@ExcelDict(type = "channel", mode = CHOICE)
private String channel;

@ExcelColumn(value = "状态", order = 3)
@ExcelDict(type = "sys.order_status", mode = LABEL, enumClass = OrderStatus.class)
private String status;

@ExcelColumn(value = "原渠道码", order = 4)
@ExcelDict(type = "channel", mode = PAIR, labelHeader = "原渠道名")
private String originalChannel;
```

只有当前类直接声明并标注 `@ExcelColumn` 的可写实例字段参与映射。普通列支持 `String`、`Integer` 和 `Boolean`。序号为唯一正整数，可跳号，按升序紧凑排布，展开后的表头必须唯一。每次传入模型类型，无需扫描包。声明不合法会在首次使用时抛 `ExcelMappingException`。暂不支持 record、继承列、嵌套路径或多个业务表。

| 字典模式 | 文件内容 | 导入与失败行为 |
| --- | --- | --- |
| `CHOICE` | 下拉显示完整选项，例如 `门店 [02]` | 按整串反查，非法或失去权限报 `DICT_CHOICE_INVALID`。同名不同码仍能选定。 |
| `LABEL` | 只写名称 | 标签必须唯一。未知或重名分别报 `DICT_LABEL_UNKNOWN`、`DICT_LABEL_AMBIGUOUS`。 |
| `PAIR` | 编码后紧跟 `labelHeader` 指定的展示列 | 只采纳有效原码。缺码但有展示、未知编码分别报 `DICT_CODE_MISSING`、`DICT_CODE_UNKNOWN`。两列均空交给业务校验。 |

字典字段必须是 `String`，显式填写 `type` 和 `mode`。只有 `PAIR` 设置 `labelHeader`。前两种模式导出遇到未知码会抛 `ExcelWriteException`，阶段为 `CONVERT`。双列保留未知原码，展示留空。

**先确认收件人有权获取全部下拉项。** `CHOICE` 会将完整候选写入隐藏工作表 `_stronger_options`，空模板也会包含这些值。隐藏表可被查看和修改。只允许披露命中项时选用 `LABEL` 或 `PAIR`。导入重新读取当前授权，工作簿内容无法扩展访问权限。

### 提供候选

- `sys.` 开头的类型必须通过 `enumClass` 绑定实现 `io.stronger.dict.DictEnum` 的[本地枚举](../../docking-example/excel-starter-example/src/main/java/example/excelstarter/OrderStatus.java)，只用枚举时无需外部查询。
- 业务类型省略 `enumClass`。在配置类中声明一个 `io.stronger.excel.dict.spi.ExcelDictOptionsProvider`，返回以类型为键的有序 `List<DictOption>`。实际应用按本次租户、语言和权限加载。下面使用模拟渠道，完整代码见[示例配置](../../docking-example/excel-starter-example/src/main/java/example/excelstarter/ExcelExampleApplication.java)。

```java
@Bean
ExcelDictOptionsProvider excelOptions() {
    return types -> Map.of("channel", List.of(
            new DictOption("01", "门店"),
            new DictOption("02", "门店"),
            new DictOption("03", "=直销, [华东]")));
}
```

每次模板、导出或导入只请求一次去重后的业务类型集合，渠道和原渠道共享这一份候选。框架仅缓存模型声明和本地枚举元数据。业务候选仅在当次操作有效。每个类型最多 1,000 项，系统和业务合计最多 10,000 项。按请求集合准确返回各组。空列表允许用于导入，空下拉组无法导出。缺组、多返、选项碰撞、超限或加载异常可检查 `ExcelDictException.reason()`。

缺少业务提供方时业务列报 `MISSING_PROVIDER`。存在多个提供方时用 `@Primary` 选定，歧义会抛 `IllegalStateException`。普通列和纯枚举可独立使用。Dict Starter 的 `DictProvider` 按已知编码查名称，Excel 下拉需要授权的完整有序候选，两者可共用应用查询服务。

## 4. 读写、校验和保存

下面的片段中，`input`、`output`、`template` 为不同的应用流。应用负责在成功或失败后关闭这些流和数据游标，写出失败的文件应丢弃。

```java
excel.writeTemplate(template, OrderRow.class);
excel.write(output, OrderRow.class, orders.iterator());

final var report = excel.read(input, OrderRow.class,
        (row, number) -> row.getChannel() == null
                ? new ValidationError("渠道", "REQUIRED", "请选择渠道") : null,
        batch -> orderService.saveBatch(batch.rows()));
```

`ValidationError`、`ReadOptions`、`ExcelBatch` 和 `ReadReport` 位于 `io.stronger.excel.model`。如需调整限额，在 `OrderRow.class` 后传入 `new ReadOptions(200, 5_000, 20)`，依次指定批大小、物理行位上限和错误数上限。消费者通过 `row.rowNumber()` 取得原行号，`row.value()` 取得 JavaBean。业务校验器返回 `null` 表示通过，错误提示请自行脱敏。

- 默认每批 1,000 个非空行，表头后最多 100,000 个物理行位，累计 100 个坏行时停止。空白行占行位，坏行占批内位置。输入上限 32 MiB，超出报 `INPUT_LIMIT`。先检查类型和公式，再处理字典，最后执行业务校验。每行只保留首错，坐标从 1 开始，提示最多 256 个字符。
- 导出最多 100,000 条。发现还有数据时写入器在第 100,001 次 `next()` 前报 `ROW_LIMIT`。部分游标和 Java Stream 会在 `hasNext()` 中预取，数据源应自行控制查询上限和副作用。行数合规的文件仍有可能超过允许导入的字节数。
- 只有保存回调正常返回才确认整批。返回 `INVALID` 时坏批未交付。返回 `LIMIT_REACHED` 时检查 `reason()`。校验器抛错时查看 `ExcelReadException.stage()` 的 `VALIDATE` 和批次的 `NOT_DELIVERED`。
- 第三批保存抛错时阶段为 `CONSUME`，`report().acknowledgedRows()` 为 2,000，`lastAcknowledgedRow()` 为 2,001。第 2,002 至 3,001 行为 `UNKNOWN`。按任务、文件版本和业务键先对账再恢复。事务、幂等和重试由应用控制。

## 5. Servlet MVC 下载

应用自行鉴权。在返回 `void` 的控制器方法中显式调用下载服务。保持响应未写入、未提交，不要先取得字符输出流。

```java
downloads.template(response, "订单模板", OrderRow.class);
// 另一个接口每次调用都新建有序的 Stream<OrderRow>
downloads.export(response, "订单.xlsx", OrderRow.class, orderService::openOrders);
```

下载名可为无点的基础名或仅带一个 `.xlsx` 后缀的名称。后缀不区分大小写，输出统一小写。空白、控制字符、路径分隔符、其他后缀和重复后缀均拒绝。响应头包含 ASCII 备用名 `download.xlsx` 和 UTF-8 原名。附件正文直接返回 XLSX 字节。

默认服务先准备候选，按需打开工厂返回的流，关闭查询流和暂存输出后才发送完整文件。模板不打开订单流。下载服务负责关闭通过工厂获得的流，Servlet 容器负责关闭响应流。为 JVM 临时目录设置访问权限并按并发量预留工作簿中间文件、上传和成品的空间。上传路由及 multipart 限额由应用配置，参见[示例配置](../../docking-example/excel-starter-example/src/main/resources/application.properties)。

原有映射、字典和读写异常保留原类型。新增的 `ExcelDownloadException` 提供 `stage()` 和 `responseCommitted()`。暂存故障为 `STAGE`，开始设置附件头到传输完成间的故障为 `TRANSFER`，发送后单独清理失败为 `CLEANUP`。并发故障时查看首因及其附加异常。响应已提交时禁止重置、拼接 JSON 或重发。即使服务器已发送也无法确认客户端收齐，清理失败需告警。

## 6. 开关、替换和退出

```yaml
stronger:
  excel:
    enabled: true
    web:
      enabled: true
```

| 条件 | 默认服务 |
| --- | --- |
| 普通 Spring Boot、纯 WebFlux 或缺少 MVC、Servlet 类型 | 仅 `strongerExcel` |
| Servlet MVC 且可唯一选定读写服务 | `strongerExcel` 和 `excelDownloads` |
| `stronger.excel.web.enabled=false` | 保留基础读写，关闭默认下载 |
| `stronger.excel.enabled=false` | 关闭两个默认服务，保留应用 Bean |

提供 `StrongerExcel` 或 `ExcelDownloads` Bean 可按类型替换默认实现。多个读写服务无主选时不创建默认下载。退出时先撤下相关路由和强制注入，处理在途模板及未对账批次。可切回手工列定义，关闭开关或移除依赖后重新启动并核对运行依赖。

## 7. 验证

在仓库根目录运行下列命令。模块测试使用本地工作簿和模拟响应，不依赖外部服务。

```bash
mvn -pl :stronger-microservices-cloud-excel-spring-boot-starter -am test
```

真实 HTTP 路径按[示例总览](../../docking-example/README.md#excel-starter)启动本机应用，下载模板、回读订单并模拟第三批失败。桌面验证请从 B2 和 B3 的下拉列表分别选择 `门店 [02]` 和 `=直销, [华东] [03]` 后另存。上传后核对 `channels` 为 `["02","03"]`，另行记录 Excel 版本。
