# Excel Core 接入指南

Excel Core 供 JDK 25 应用读写单工作表 XLSX。导入时按原始行列报告错误，整批校验通过才调用保存方法。导出时应用交给组件一个迭代器，可按页获取数据。

只需展示当前页命中的标签时，使用本指南的分页示例。需要从枚举或业务字典生成下拉、反查原码时，参考 [Excel Dict 接入指南](../stronger-microservices-cloud-excel-dict/README.md)。

## 1. 引入依赖

从源码使用时，在仓库根目录执行 `mvn clean install`。业务应用继承 [Stronger Parent](../../pom.xml) 或导入[框架 BOM](../../stronger-microservices-cloud-dependencies/pom.xml)，保留自己的应用版本，再声明依赖。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-excel-core</artifactId>
</dependency>
```

[组件 POM](pom.xml) 引入 Apache POI。应用无需手动添加 POI、Spring、Servlet 或 Dict Core。纯 Java 应用如果没有日志后端，可能看到 Log4j API 找不到日志实现的提示。可沿用应用现有的日志桥接，或参考[命令行示例](../../docking-example/excel-core-example/pom.xml)在运行时引入 `log4j-core`。已有日志实现时避免重复添加。

## 2. 声明列与行对象

按用途导入以下类型。完整的导入语句见 [ExcelExample](../../docking-example/excel-core-example/src/main/java/example/excel/ExcelExample.java) 和 [OrderRow](../../docking-example/excel-core-example/src/main/java/example/excel/OrderRow.java)。

| 用途 | 包名 | 公开类型 |
| --- | --- | --- |
| 读写入口与列定义 | [`io.stronger.excel`](src/main/java/io/stronger/excel/) | `ExcelIO`、`ExcelSchema` |
| 读取选项、批次与校验结果 | [`io.stronger.excel.model`](src/main/java/io/stronger/excel/model/) | `ReadOptions`、`ExcelBatch`、`ReadReport`、`ValidationError` |
| 捕获读写异常 | [`io.stronger.excel.exception`](src/main/java/io/stronger/excel/exception/) | `ExcelReadException`、`ExcelWriteException` |

应用提供无参构造的行对象。这里用 `OrderRow` 的两个字段展示最小接入，完整示例还包含状态与渠道列。

```java
final var orders = ExcelSchema.bean("订单", OrderRow::new)
        .text("订单号", row -> row.orderNo, (row, value) -> row.orderNo = value)
        .integer("数量", row -> row.quantity, (row, value) -> row.quantity = value)
        .build();
```

读写共用一份列声明。表名为“订单”，第一行必须依次为“订单号”和“数量”。普通列方案在交付前拒绝缺列、重列、多列、错序或多个工作表。只处理单行表头和明确的列类型，不处理 XLS、合并表头、公式计算或模板填充。

| 声明 | Java 类型 | 读写规则 |
| --- | --- | --- |
| `text` | `String` | 文本 `001` 保留前导零，数值型单号会报类型错误。导出 `=1+1` 仍是文本。 |
| `integer` | `Integer` | 只收数值单元格，必须是 −2,147,483,648 至 2,147,483,647 内的整数。文本 `"1"`、小数和越界值会报错。 |
| `bool` | `Boolean` | 只收布尔单元格，保留 `false`。数值 `0` 应用整数列。 |

行对象工厂每次应返回新实例。缺失或空单元格赋 `null`，后面的列保留原位。全空或全空白行跳过，其他行的文本保留首尾空白。遇到公式记录行错误，忽略缓存结果。

扩展库可以通过 `textGroup` 把一个字符串属性映射到一至两个连续文本列。`TextGroup` 的编码函数返回等宽列表，解码函数接收保留空位的文本并返回 `TextConversion`，失败时给出组内列的 `ValidationError`。仅单列可声明 `Dropdown`，此时允许业务表之后有一张隐藏的 `_stronger_options` 表。收件人可提取全部下拉文本。普通列无需使用这些接口。

## 3. 导入并核对保存进度

应用提供输入流 `input` 和同步保存方法 `orderService.saveBatch(ExcelBatch<OrderRow> batch)`。校验器收到行对象和物理行号，返回 `null` 表示通过。拒绝时返回已声明列名、稳定错误码和脱敏提示，提示最多保留 256 个字符。

```java
final var report = ExcelIO.read(input, orders, ReadOptions.defaults(),
        (row, number) -> row.quantity == null || row.quantity <= 0
                ? new ValidationError("数量", "POSITIVE", "数量必须为正整数")
                : null,
        orderService::saveBatch);

for (final var issue : report.errors()) {
    System.out.printf("第%d行第%d列 %s%n",
            issue.rowNumber(), issue.columnNumber(), issue.error().message());
}
```

`batch.number()`、行号和列号从 1 开始。用 `batch.firstRow()` 和 `batch.lastRow()` 查看范围。遍历 `batch.rows()` 可取每项的 `rowNumber()` 和 `value()`。批次列表是只读快照，业务对象由应用管理。只做检查时可传入 `batch -> { }`，此时确认数只表示空回调已返回。

| 限额 | 默认值 | 生效方式 |
| --- | --- | --- |
| 原始输入 | 32 MiB | 先限长暂存。多一个字节即抛出 `INPUT_LIMIT` 异常，零交付。 |
| `batchSize` | 1,000 | 按非空行划批，坏行占一个位置。正常结束时交付有效尾批。 |
| `maxRows` | 100,000 | 取工作表行号减 1。空行与跳过的物理行位也占限额。 |
| `maxErrors` | 100 | 每个坏行只记录首个问题。转换失败的行跳过业务校验。 |

用 `new ReadOptions(batchSize, maxRows, maxErrors)` 按次调整后三项。三个参数须为正数，批大小不能超过行数上限。错误选项在读取前拒绝。

**保存方法正常返回后才确认本批。** `checkedRows()` 等于 `validRows()` 加 `invalidRows()`。通过校验的行可能仍在未交付的批次中。用 `acknowledgedBatches()`、`acknowledgedRows()` 和 `lastAcknowledgedRow()` 核对回调结果，尚无确认时最后行号为 `null`。

| 观察点 | 应用如何处理 |
| --- | --- |
| `COMPLETED` | 已到文件末尾。仅有表头时无回调。 |
| `INVALID` | 首个坏批整批不交付，最多检查到本批末。按 `errors()` 修正数据，核对前面已确认的批次。 |
| `LIMIT_REACHED` | 看 `reason()` 区分 `ROW_LIMIT` 与 `ERROR_LIMIT`。保留已有错误明细，停止时不补交未完成批次。 |
| `ExcelReadException` | 用 `stage()` 和 `report()` 获取阶段和进度。若 `batch()` 非空，再查 `delivery()`。校验器抛错时本批为 `NOT_DELIVERED`，保存抛错时为 `UNKNOWN`。原始原因仅供受控排障。 |

例如文件无空行，第三批保存抛错时，已有 3,000 行通过校验，确认 2,000 行，最后确认工作表第 2,001 行。第 2,002 至 3,001 行的保存结果未知。先按任务、文件版本及订单号核对实际写入，再决定补齐或重试。组件不会自动重放、回滚或持久化断点。应用需要自行处理事务和幂等，避免在真实保存完成前从回调返回。

## 4. 导出并发布文件

```java
try (final var cursor = orderService.streamOrders();
     final var output = Files.newOutputStream(staging)) {
    ExcelIO.write(output, orders, cursor.iterator());
}
Files.move(staging, destination);
```

应用创建同目录临时文件 `staging` 并负责关闭流和数据源。建议把上面的代码放入 `try/finally`，在 `finally` 中执行 `Files.deleteIfExists(staging)`。只有工作簿写出、内部清理、外部流和游标关闭全部成功后才发布。完整代码见 [ExcelExample.publish](../../docking-example/excel-core-example/src/main/java/example/excel/ExcelExample.java)。

- 空集合只写表头。写入窗口为 100 行，导出上限固定为 100,000 条。发现还有下一条时抛出 `ROW_LIMIT`，丢弃该次输出。
- 捕获 `ExcelWriteException` 后用 `stage()` 区分初始化、取数、转换、写入和清理故障。`processedRows()` 只计写入工作簿的完整数据行，无法证明文件已发布。首因见 `getCause()`，叠加的清理失败见首因的 `getSuppressed()`。
- 输入流、输出流和游标均由应用关闭。组件清理自身的工作簿及临时文件。临时目录需要可写且留有空间。32 MiB 只限制原始输入，共享字符串、解压内容和写出临时文件还会占用堆和磁盘。

## 5. 运行独立示例

在仓库根目录安装框架后执行（macOS / Linux）。

```bash
mvn -f docking-example/excel-core-example/pom.xml clean verify dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
cd docking-example/excel-core-example
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" example.excel.ExcelExample
cd ../..
```

[OrderPages](../../docking-example/excel-core-example/src/main/java/example/excel/OrderPages.java) 由应用组合 Dict Core。每个非空页调用一次 `DictResolver.resolve`，8 个状态及渠道字段去重为 5 个键。写单元格时直接读取组装好的标签。渠道 `01` 和 `02` 都展示“门店”，`99` 的标签留空，导入只采纳原码。

[示例输出](../../docking-example/README.md#excel-单表读写)展示正常导入 8 行、第三批被拒绝、第三批保存结果未知和第二页字典加载失败。示例每批 2 行，便于比较确认数相同的两种失败。所有数据在本地生成，退出前清理示例文件。

## 6. 移除

先停用导入导出入口，核对已保存批次及未发布输出。移除调用和 `stronger-microservices-cloud-excel-core` 依赖后重新构建，用 `mvn dependency:tree -Dscope=runtime -Dincludes=org.apache.poi` 检查剩余来源。其他模块如仍使用 POI，应保留其依赖。
