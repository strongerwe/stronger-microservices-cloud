# Excel Dict 接入指南

Excel Dict 让订单中的字符串编码和 Excel 中的可读文本双向转换。填表人选中“门店 [02]”，保存方法收到 `"02"`。系统状态来自本地枚举，业务渠道由应用在每次读写时按权限批量提供。

**先核对授权范围。** 下拉会把当前类型的全部候选写入隐藏表。拿到文件的人可以提取它们，包括未在订单中出现的项。只有收件人可查看完整集合时才用 `choice`。只允许展示命中项时，用 `label`、`pair` 或 [Excel Core 分页示例](../../docking-example/excel-core-example/src/main/java/example/excel/OrderPages.java)。后者也适合无法一次提供完整集合的高基数字典。

## 引入依赖

使用 JDK 25，继承 [Stronger Parent](../../pom.xml) 或导入 [BOM](../../stronger-microservices-cloud-dependencies/pom.xml)。从源码接入时先在仓库根目录执行 `mvn -DskipTests clean install`，确保新版 BOM 和两个 Core 一起安装。应用只需声明以下依赖。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-excel-dict</artifactId>
</dependency>
```

[扩展](pom.xml) 带入 Excel Core 和 Dict Core，Excel Core 提供 XLSX 引擎。无需 Spring、数据库或 Redis。命令行应用缺少日志后端时可参考[示例 POM](../../docking-example/excel-dict-example/pom.xml)的运行时依赖。已有日志桥接时沿用应用配置。

## 选择列模式

| 声明 | 单元格示例 | 导入规则 | 导出限制 |
| --- | --- | --- | --- |
| `choice` | 门店 [02] | 整串匹配，同名选项按原码区分 | 生成下拉。空组或不同项的完整文本相同会在准备时失败 |
| `label` | 已支付 | 只接受唯一标签，未知和同名多码分别报错 | 存在重名就拒绝导出。名称可能被复用时应换用带编码的模式 |
| `pair` | 02、门店，两列相邻 | 仅采纳当前有效编码，展示文本的修改不改变编码 | 未知码如 `99` 原样保留，展示列空白，再导入时会报未知码 |

三种模式都保留前导零、大小写和非空文本的首尾空格，不拆分逗号或方括号。空单元格对应 `null`，由业务校验决定是否必填。全空白行跳过。双列的展示列同样接受基础类型和公式检查。业务应保证原码不会被重新分配。

### 声明订单列

[完整订单类与状态枚举](../../docking-example/excel-dict-example/src/main/java/example/exceldict/OrderRow.java)包含一个实现 `io.stronger.dict.DictEnum` 的 `Status`。示例使用 `io.stronger.excel.dict.ExcelDictSchema`，静态导入同包下 `DictSource.business` 和 `DictSource.system`。

```java
final var orders = ExcelDictSchema.bean("订单", OrderRow::new)
        .text("订单号", r -> r.id, (r, v) -> r.id = v)
        .choice("渠道", business("channel"), r -> r.channel, (r, v) -> r.channel = v)
        .label("状态", system("sys.order_status", OrderRow.Status.class), r -> r.status, (r, v) -> r.status = v)
        .pair("原渠道码", "原渠道名", business("channel"), r -> r.original, (r, v) -> r.original = v)
        .build();
```

表头依次为订单号、渠道、状态、原渠道码、原渠道名。普通列还支持 `integer` 和 `bool`。构建时拒绝重复表头、非法表名、系统字典冲突绑定、空枚举、空白项或重复编码。系统类型以 `sys.` 开头，后缀非空，选项按声明顺序读取。业务类型不得使用该前缀。

### 准备候选

仅有系统枚举时使用 `ExcelDictIO.local()`。包含业务列时，用 `ExcelDictIO.using(channelService::loadOptions)` 绑定 [ExcelDictOptionsProvider](src/main/java/io/stronger/excel/dict/spi/ExcelDictOptionsProvider.java)。下面演示向同一收件人授权三个渠道。实际应用应按当前租户、语言和收件人范围查询。

```java
final var excel = ExcelDictIO.using(types -> Map.of("channel", List.of(
        new DictOption("01", "门店"),
        new DictOption("02", "门店"),
        new DictOption("03", "=直销, [华东]"))));
```

- `DictOption` 位于 `io.stronger.excel.dict.model`。方法接收只读的 `Set<String>`，返回 `Map<String, List<DictOption>>`。示例中两列复用 `channel`，每次读或写都只请求一次 `channel`。纯枚举请求不会调用提供方。
- 请求哪些类型就返回哪些类型。按展示顺序给出完整列表，编码和标签均须非空白，编码在类型内唯一。每类最多 1,000 项，系统与业务合计最多 10,000 项，重复类型只计一次。查询时可多探测一项以发现超限，禁止截断。
- 有权访问但没有选项时显式返回空列表。此时下拉导出连空模板也会被拒绝。导入时非空输入按对应列报错，空值仍交给业务。缺组、多返、空引用和超时都属于准备故障。应用负责超时和连接管理。
- 一次操作的所有批次共用当次索引，下一次操作重新加载。列声明不保存业务候选。并发复用提供方时，应用负责正确传递每个请求的权限和语言。

## 导出和导入

下面是独立的调用片段。应用提供输出流、迭代器、输入流和同步保存方法。读取模型位于 `io.stronger.excel.model`。

```java
// 生成空模板
excel.write(output, orders, Collections.emptyIterator());

// 另一次调用，导出业务数据
excel.write(dataOutput, orders, orderIterator);

// 导入，整批有效才调用保存方法
final var report = excel.read(input, orders, ReadOptions.defaults(),
        (row, number) -> row.id == null || row.id.isBlank()
                ? new ValidationError("订单号", "REQUIRED", "请填写订单号") : null,
        service::saveBatch);
```

仅下拉方案在可见业务表后生成隐藏的 `_stronger_options`，同源列共用一个命名区域，列表校验覆盖第 2 至 100,001 行。导入允许只保留正确的可见业务表，也允许附带这张末尾隐藏表。无下拉方案只接收单表。文件内的候选和校验规则不参与授权，删除规则或手动粘贴也要按当前候选校验。旧模板中的改名项可能失效。

### 诊断和恢复

| 时点 | 观察结果 | 应用处理 |
| --- | --- | --- |
| 准备 | [ExcelDictException](src/main/java/io/stronger/excel/dict/exception/ExcelDictException.java) 的 `reason()` 区分缺少提供方、加载失败、返回错误、限额及模式冲突 | 此时尚未读取输入、探测迭代器、写出字节或回调。修正来源后再执行 |
| 文件结构 | `ExcelReadException` 的 `FORMAT` | 核对表名、表头、表数、顺序与隐藏状态 |
| 数据校验 | `report.errors()` 保留从 1 开始的原始行列和脱敏提示 | 先检查单元格类型和公式，再按声明顺序检查字典，最后调用业务校验器。每行只报首错。业务提示自行脱敏，最多 256 个字符 |
| 批次 | `INVALID` 表示坏批未交付，`LIMIT_REACHED` 优先报告行位或错误数触限 | 核对 `acknowledgedRows()` 和 `lastAcknowledgedRow()`，避免重复保存已确认的批次 |
| 回调 | 校验器抛错为 `VALIDATE` 和 `NOT_DELIVERED`，保存抛错为 `CONSUME` 和 `UNKNOWN` | 从 `batch()` 读取范围，按任务、文件版本和业务键对账。组件不自动重试 |
| 写出 | `choice` 或 `label` 遇未知码时抛 `ExcelWriteException`，阶段为 `CONVERT`。清理失败也会抛错 | `processedRows()` 只统计完整业务行。保留首因和附加异常用于受控排障，失败输出一律丢弃 |

字典行错误包括 `DICT_CHOICE_INVALID`、`DICT_LABEL_UNKNOWN`、`DICT_LABEL_AMBIGUOUS`、`DICT_CODE_MISSING` 和 `DICT_CODE_UNKNOWN`。双列缺编码但有标签，或原码未获授权，均定位到编码列。

输入上限 32 MiB，默认每批 1,000 个非空行，最多 100,000 个业务行位和 100 个坏行。坏行占批内位置，首个坏批整体停止交付。导出最多 100,000 行。外部流与游标由应用关闭。先写同目录临时文件，写出、清理、关闭全部成功后再发布，详见 [ExcelDictExample.template](../../docking-example/excel-dict-example/src/main/java/example/exceldict/ExcelDictExample.java) 和 [Excel Core 资源说明](../stronger-microservices-cloud-excel-core/README.md)。

## 桌面 Excel 验证

先执行[命令行示例](../../docking-example/README.md#excel-字典列)，核对三种模式以及坏批拒绝、保存异常和准备失败。随后从仓库根目录执行以下命令，目标文件应为新路径。

```bash
cd docking-example/excel-dict-example
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" example.exceldict.ExcelDictExample template target/orders.xlsx
```

1. 在桌面 Microsoft Excel 打开 `target/orders.xlsx`。在“订单”表 B2 通过下拉选择 `门店 [02]`，B3 选择 `=直销, [华东] [03]`。不要手工键入公式。此步骤只验证渠道，其他列可留空。
2. 另存为同目录的 `saved.xlsx`，记录客户端版本并关闭文件。回到上一步的终端运行下方命令。
3. 预期打印 `回读原码 [B2=02, B3=03]`。核对实际值和位置，保留客户端版本及结果。重新构建会清空 `target`，需要留存的文件应提前移出。

```bash
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" example.exceldict.ExcelDictExample check target/saved.xlsx
cd ../..
```

## 上线与退出

先部署支持字典列的读取端，再分发新模板。退出时停止发放新模板，保留读取端处理在途文件，或按原码重新导出普通单表。核对已保存和结果未知的批次后，移除扩展调用与依赖。若仍使用基础读写，显式引入 Excel Core，复跑单表往返并核对运行依赖。无需数据库变更。
