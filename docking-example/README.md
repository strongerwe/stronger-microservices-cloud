# 组件对接示例

从业务项目的角度接入独立 Java 库或 Starter。[实体与响应转换](#实体与响应转换)、[分页与排序](#分页与排序)、[MyBatis Starter](#mybatis-starter)、[MyBatis-Plus 分页](#mybatis-plus-分页)、[MyBatis JSON 列表映射](#mybatis-json-列表映射)、[字典解析](#字典批量解析)、[Excel 单表读写](#excel-单表读写)和 [Excel 字典列](#excel-字典列)直接在命令行运行。HTTP 示例默认仅监听 `127.0.0.1`，只有 Redis 示例需要额外服务。

| 示例 | 默认端口 | 观察什么 | HTTP 请求 |
| --- | --- | --- | --- |
| [Excel Starter](#excel-starter) | 28087 | 下载订单模板、填表后导回原码，模拟第三批保存失败 | [requests.http](excel-starter-example/requests.http) |
| [Dict](#dict) | 28086 | 相同编码按系统状态和业务渠道得到不同标签，比较属性回填与 Jackson 追加 | [requests.http](dict-starter-example/requests.http) |
| [Context](#context) | 28083 | 响应头、正文和日志使用同一个跟踪号，嵌套调用后恢复外层值 | [requests.http](context-starter-example/requests.http) |
| [Log](#log) | 28084 | 订单入参、响应和嵌套字段过滤 | [requests.http](log-starter-example/requests.http) |
| [Redis](#redis) | 28085 | 按订单号加锁，分别读写字符串、JSON 和 Hash | [requests.http](redis-starter-example/requests.http) |
| [Feign](#feign) | 28081、28082 | 用订单响应头中的跟踪号查两端日志，区分业务拒绝与 HTTP 错误 | [requests.http](feign-starter-example/requests.http) |

## 构建与启动

使用 JDK 25 和 Maven。以下命令都在**仓库根目录**执行。先安装框架，再构建独立的示例工程。示例不参与框架默认构建。

```bash
mvn -DskipTests clean install
mvn -f docking-example/pom.xml clean package
```

只构建一个示例时，第二条命令可改为 `mvn -f docking-example/log-starter-example/pom.xml clean package`。也可以在 IDE 中打开 [docking-example/pom.xml](pom.xml)，运行各应用的启动类，再用对应的 `requests.http` 或下方的 curl 命令发送请求。

示例目录名和 Maven `artifactId` 保持一致。核心库采用 `<能力名>-core-example`，独立扩展采用 `<能力名>-<扩展名>-example`，Starter 采用 `<能力名>-starter-example`。同一示例涉及多个应用时，按业务角色命名子目录，如 `orders` 和 `inventory`。框架依赖使用完整坐标。示例应用的版本为 `1.4.2`，独立于框架版本。

如需更换端口，在启动命令后添加 `--server.port=新端口`，同时调整请求地址。日志相对于应用的启动目录写入。验证完成后，在启动应用的终端按 Ctrl+C 停止。

## 实体与响应转换

[示例入口](convert-core-example/src/main/java/example/order/ConvertExample.java) · [读取映射](convert-core-example/src/main/java/example/order/convert/OrderConvert.java) · [写入映射](convert-core-example/src/main/java/example/order/convert/OrderWriteConvert.java) · [接入指南](../stronger-microservices-cloud-core/stronger-microservices-cloud-convert-core/README.md)

先安装框架，再从仓库根目录执行。示例使用内存中的订单，无需启动外部服务。

```bash
mvn -f docking-example/convert-core-example/pom.xml clean verify dependency:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
(cd docking-example/convert-core-example && java -cp "target/classes:$(cat target/classpath.txt)" example.order.ConvertExample)
```

详情只显示 `orderId`、`status`、`amount`。订单总数为 5，第 2 页按 103、102 的顺序返回两笔。带标签的结果中，状态 `01` 显示「已支付」，`02` 保留原码且标签为 `null`。新增和局部更新的字段限制见[写入测试](convert-core-example/src/test/java/example/order/OrderWriteConvertTest.java)。

## 分页与排序

[示例入口](pagination-core-example/src/main/java/example/pagination/PaginationExample.java) · [内存仓储](pagination-core-example/src/main/java/example/pagination/OrderRepository.java) · [分批导出](pagination-core-example/src/main/java/example/pagination/OrderExport.java) · [分页接入指南](../stronger-microservices-cloud-core/stronger-microservices-cloud-pagination-core/README.md)

先安装框架。从仓库根目录执行以下命令，或在 IDE 中运行 `example.pagination.PaginationExample`。无需数据库、Web 容器或 Redis。

```bash
mvn -f docking-example/pagination-core-example/pom.xml clean verify dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
cd docking-example/pagination-core-example
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" example.pagination.PaginationExample target/orders.xlsx
cd ../..
```

6 笔订单中有 5 笔已支付，创建时间相同。第二页按编号倒序返回 103、102，同时显示原码与字典标签。传入新文件路径时，示例另行导出全部 5 笔匹配订单。列表计数一次，分批导出不再计数。省略文件路径时只查询列表，已有文件不会被覆盖。

## MyBatis Starter

[启动入口](mybatis-starter-example/src/main/java/example/starter/MybatisStarterExample.java) · [订单 Mapper](mybatis-starter-example/src/main/java/example/starter/OrderMapper.java) · [查询 XML](mybatis-starter-example/src/main/resources/example/starter/OrderMapper.xml) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-mybatis/README.md#mybatis-starter)

先在框架根目录执行 `mvn clean install`，再从根目录运行以下命令。示例以非 Web 方式启动 Boot 和 H2，在独立内存库创建七笔模拟订单。测试通过 `-am` 同时构建 JSON 示例，复用其 Mapper 与转换逻辑。可执行 JAR 只演示分页。

```bash
mvn -f docking-example/pom.xml -pl mybatis-starter-example -am clean verify
java -jar docking-example/mybatis-starter-example/target/mybatis-starter-example-1.4.2.jar
```

应用没有手工声明分页插件。范围 1 内有五笔状态为 `01` 的订单，按编号降序，每页两条。以下两行输出后，应用关闭连接池并退出。

```text
BaseMapper PageResult[pageNo=2, pageSize=2, total=5, items=[103, 102]]
XML PageResult[pageNo=2, pageSize=2, total=5, items=[103, 102]]
```

[分页测试](mybatis-starter-example/src/test/java/example/starter/OrderPageTest.java)对照默认分页、宿主接管与关闭后缺插件的结果。[联合测试](mybatis-starter-example/src/test/java/example/json/StarterJsonTest.java)验证按列 JSON 映射、百行订单转换和批量字典读取。

## MyBatis-Plus 分页

[运行入口](mybatis-core-example/src/main/java/example/mybatis/MybatisExample.java) · [订单仓储](mybatis-core-example/src/main/java/example/mybatis/OrderRepository.java) · [查询 XML](mybatis-core-example/src/main/resources/example/mybatis/OrderMapper.xml) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-mybatis/README.md)

先安装框架，再从仓库根目录执行。示例在 H2 内存库初始化订单和明细，无需启动外部数据库。

```bash
mvn -f docking-example/mybatis-core-example/pom.xml clean verify dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
cd docking-example/mybatis-core-example
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" example.mybatis.MybatisExample target/orders.xlsx
cd ../..
```

BaseMapper 和 XML 均应输出第 2 页、总数 5、订单编号 103 和 102。103 的两条明细只占一个订单位置。传入新文件路径时还会导出编号 104 至 101 的 4 笔订单。省略路径只查询，已有文件不会被覆盖。

## MyBatis JSON 列表映射

[运行入口](mybatis-json-example/src/main/java/example/json/MybatisJsonExample.java) · [字段注解](mybatis-json-example/src/main/java/example/json/OrderRow.java) · [读写 XML](mybatis-json-example/src/main/resources/example/json/OrderMapper.xml) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-mybatis/README.md#json-列表映射)

先在仓库根目录安装框架，再运行以下命令。示例使用独立 H2 内存库，关闭连接后数据释放，无需外部服务。

```bash
mvn -f docking-example/mybatis-json-example/pom.xml clean verify dependency:build-classpath -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cd docking-example/mybatis-json-example
java -cp "target/classes:$(cat target/classpath.txt)" example.json.MybatisJsonExample
cd ../..
```

示例用 XML 将订单 100 的审核人更新为 `[7]`。BaseMapper 与 XML 各打印一行，均应包含 `total=100`、`orderId=100`、`status=05`、`statusLabel=已取消` 和 `reviewerIds=[7]`。标签 `["01","a,b","01",""]` 保持 4 项。测试还覆盖显式清空、部分更新时保留原值、错误类型、事务回滚以及每页 3 次 SQL。

## 字典批量解析

[示例入口](dict-core-example/src/main/java/example/dict/DictExample.java) · [状态枚举](dict-core-example/src/main/java/example/dict/OrderStatus.java) · [业务提供方](dict-core-example/src/main/java/example/dict/BusinessDictProvider.java) · [接入指南](../stronger-microservices-cloud-core/stronger-microservices-cloud-dict-core/README.md)

先按上方步骤安装框架。示例使用内存数据，无需 Web 容器、数据库或 Redis。在 IDE 中运行 `example.dict.DictExample`，或从仓库根目录执行以下命令（macOS / Linux）。

```bash
mvn -f docking-example/dict-core-example/pom.xml clean verify dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
cd docking-example/dict-core-example
java -cp "target/classes:$(cat target/classpath.txt)" example.dict.DictExample
cd ../..
```

同一页 100 行订单有三种状态和两种渠道。纯系统样例只查状态，纯业务与混合样例同时查状态和渠道。每种业务类型模拟一次读取。预期控制台输出如下。

```text
纯业务 字段=200 命中键=5 业务调用=1 模拟读取=2 前两项=[待支付, 小程序]
纯系统 字段=100 命中键=3 业务调用=0 模拟读取=0 前两项=[待支付, 已支付]
混合 字段=200 命中键=5 业务调用=1 模拟读取=1 前两项=[待支付, 小程序]
未知状态 code=99 label=null
漏注册 系统字典类型未注册，业务累计调用=2
```

最后两次请求都未新增业务调用。未知码保留原值，漏注册的系统类型使整批失败。程序运行后自行退出，无需清理服务或数据。

## Excel 单表读写

[示例入口](excel-core-example/src/main/java/example/excel/ExcelExample.java) · [订单列定义](excel-core-example/src/main/java/example/excel/OrderRow.java) · [分页字典解析](excel-core-example/src/main/java/example/excel/OrderPages.java) · [接入指南](../stronger-microservices-cloud-core/stronger-microservices-cloud-excel-core/README.md)

安装框架后，在 IDE 中运行 `example.excel.ExcelExample`，或在仓库根目录执行以下命令（macOS / Linux）。

```bash
mvn -f docking-example/excel-core-example/pom.xml clean verify dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
cd docking-example/excel-core-example
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" example.excel.ExcelExample
cd ../..
```

示例生成两页共 8 条订单，每页解析一次字典，每批导入 2 行。下面两次导入都只确认了 4 行。第一次可以直接修正校验错误，第二次需要先核实保存结果。示例还会模拟第二页字典读取失败，并在退出前清理所有示例文件。

```text
按页解析=2 业务查询=2 游标已关闭
正常导入 确认=8 渠道原码=[01, 02, 99, 01, 01, 02, 99, 01]
校验拒绝 第7行第2列 确认=4 第三批未调用保存
保存异常 确认=4 第6至7行=UNKNOWN 请先对账
按页解析=2 业务查询=2 游标已关闭
第二页字典加载失败 已丢弃临时输出，未发布文件
```

## Excel 字典列

[示例入口](excel-dict-example/src/main/java/example/exceldict/ExcelDictExample.java) · [订单列和枚举](excel-dict-example/src/main/java/example/exceldict/OrderRow.java) · [接入指南](../stronger-microservices-cloud-core/stronger-microservices-cloud-excel-dict/README.md)

安装框架后，在仓库根目录运行以下命令。示例同时使用业务渠道下拉、系统状态标签和原渠道双列，按两行一批保存。

```bash
mvn -f docking-example/excel-dict-example/pom.xml clean verify dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
cd docking-example/excel-dict-example
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" example.exceldict.ExcelDictExample
cd ../..
```

```text
确认=3 首单渠道=02 状态=02 原渠道=01
第4行第2列 DICT_CHOICE_INVALID 已确认=2
保存异常 第2批=UNKNOWN 已确认=2 先对账
准备失败 MISSING_PROVIDER 未发布文件
```

第二批校验失败时没有调用保存。保存抛错时需核实第二批的实际写入结果。要生成可填写的模板并核对原码，见[桌面 Excel 验证步骤](../stronger-microservices-cloud-core/stronger-microservices-cloud-excel-dict/README.md#桌面-excel-验证)。

## Excel Starter

[订单列声明](excel-starter-example/src/main/java/example/excelstarter/OrderRow.java) · [渠道候选](excel-starter-example/src/main/java/example/excelstarter/ExcelExampleApplication.java) · [订单接口](excel-starter-example/src/main/java/example/excelstarter/OrderController.java) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-excel/README.md)

按上面的构建步骤打包后，在仓库根目录启动示例。数据均为模拟订单，日志写到控制台，无需数据库、Redis 或字典服务。

```bash
java -jar docking-example/excel-starter-example/target/excel-starter-example-1.4.2.jar
```

另开终端，用临时目录保存示例文件。也可以在 IDE 执行 [requests.http](excel-starter-example/requests.http)。

```bash
cd "$(mktemp -d)"
base=http://127.0.0.1:28087/orders
curl -fsS -D - "$base/template" -o template.xlsx
curl -fsS "$base/export" -o orders.xlsx
curl -fsS -F file=@orders.xlsx "$base/import"
```

空模板的业务表只有表头。订单文件中 B2、B3 分别显示 `门店 [02]` 和 `=直销, [华东] [03]`。上传订单文件后，预期 `status=COMPLETED`、`channels=["02","03"]`、`report.acknowledgedRows=2`。每次操作在控制台显示一次“加载订单字典，类型数 1”。

在桌面 Excel 打开 `template.xlsx`，从 B2、B3 下拉列表依次选择上述两项，另存为同目录的 `filled.xlsx`。在刚才的终端继续执行以下命令，核对第一条请求返回的原码，再观察第三批保存失败。

```bash
curl -fsS -F file=@filled.xlsx "$base/import"
curl -fsS "$base/export?count=3000" -o batches.xlsx
curl -i -F file=@batches.xlsx "$base/import?failThird=true"
```

最后一条请求预期 HTTP 409、`stage=CONSUME`、`batch.delivery=UNKNOWN`。前两批已确认 2,000 行，第 2,002 至 3,001 行需先对账。示例没有实际写库。停止应用后可清理下载和另存的样本文件。追加 `--stronger.excel.web.enabled=false` 重启时，示例会撤下依赖下载服务的整个订单控制器，模板请求返回 404，基础读写服务仍可用。

## Dict

[订单接口](dict-starter-example/src/main/java/example/dict/OrderController.java) · [字段注解](dict-starter-example/src/main/java/example/dict/OrderCodes.java) · [业务提供方](dict-starter-example/src/main/java/example/dict/DictExampleApplication.java) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-dict/README.md)

完成上方构建后，在仓库根目录启动应用。状态来自系统枚举，渠道使用内存数据，无需数据库或 Redis。

```bash
java -jar docking-example/dict-starter-example/target/dict-starter-example-1.4.2.jar
```

另开终端执行以下请求，或直接运行 [requests.http](dict-starter-example/requests.http)。

```bash
curl -s http://127.0.0.1:28086/orders
curl -s http://127.0.0.1:28086/orders/append
curl -s 'http://127.0.0.1:28086/orders?channel=99'
curl -i 'http://127.0.0.1:28086/orders?channel=offline'
```

第一条返回成功包装的两行订单，首行两个 `"01"` 分别对应“已支付”和“小程序”。第二条直接返回单个对象，Jackson 追加相同标签。第三条保留未知渠道 `"99"`，首行 `channelLabel` 为空。第四条模拟渠道查询失败，由示例返回 HTTP 503 和业务码 `"-1"`。示例不写入外部数据，停服即可。

## Context

[示例代码](context-starter-example/src/main/java/example/context/TraceController.java) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-context/README.md)

```bash
java -jar docking-example/context-starter-example/target/context-starter-example-1.4.2.jar
```

另开终端发送两次请求。

```bash
curl -i -H 'X-Trace-Id: client-42' http://127.0.0.1:28083/trace
curl -i http://127.0.0.1:28083/trace/nested
```

第一条请求默认忽略外部的 `client-42`，响应头 `X-Trace-Id`、正文和控制台日志中的编号相同。第二条请求会分配新的请求编号。返回的 `before` 和 `after` 都与该次响应头相同，`inner` 为 `order-42`。

## Log

[示例代码](log-starter-example/src/main/java/example/log/OrderController.java) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-log/README.md)

```bash
java -jar docking-example/log-starter-example/target/log-starter-example-1.4.2.jar
```

分别提交自定义请求对象和 Map，使用模拟值查看文件日志。

```bash
curl -i -H 'Content-Type: application/json' \
  -d '{"orderId":"42","token":"demo-token","receiver":{"city":"杭州","mobile":"demo-mobile"}}' \
  http://127.0.0.1:28084/orders
curl -i -H 'Content-Type: application/json' \
  -d '{"orderId":"43","token":"demo-token","mobile":"demo-mobile"}' \
  http://127.0.0.1:28084/orders/map
grep -F '提交订单' logs/log-starter-example.log
```

每次调用都有一条入参和一条响应，共用同一个调用标识。第一条入参保留 `orderId` 和 `receiver.city`，第二条只保留 `orderId`。日志中看不到 `demo-token` 和 `demo-mobile`。

## Redis

[缓存与加锁](redis-starter-example/src/main/java/example/redis/OrderCache.java) · [连接配置](redis-starter-example/src/main/resources/application.properties) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-redis/README.md)

准备一个独立的测试 Redis。默认连接 `127.0.0.1:6379`，可在启动命令后追加 `--spring.data.redis.port=测试端口`。写入请求会覆盖同一订单号的示例键。

```bash
java -jar docking-example/redis-starter-example/target/redis-starter-example-1.4.2.jar
```

```bash
curl -i -X PUT -H 'Content-Type: application/json' \
  -d '{"status":"paid","item":{"sku":"A42","quantity":2},"channel":"web"}' \
  http://127.0.0.1:28085/orders/42
curl -i http://127.0.0.1:28085/orders/42
```

写入成功返回 204。读取成功返回 200 和刚写入的订单，缓存缺失返回 404。将 `paid` 改为 `shipped` 再次写入，可验证同一订单的更新。

| Redis 键 | 内容 |
| --- | --- |
| `demo:redis:order:42:status` | 字符串订单状态 |
| `demo:redis:order:42:item` | JSON 商品明细，默认序列化器写入 `@type` 信息，按 `Order.Item` 读取 |
| `demo:redis:order:42:meta` | Hash 的 `channel` 字段 |
| `demo:redis:lock:order:42` | 写入期间持有的锁，方法结束后释放 |

三个缓存键的有效期均为 5 分钟。Controller 通过 Spring 代理调用 `OrderCache.save`。锁只协调同一订单的写入，多条 Redis 命令仍然各自执行，读取时可能遇到更新中的数据。

## Feign

[订单调用方](feign-starter-example/orders/) · [库存服务](feign-starter-example/inventory/) · [接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-feign/README.md)

库存应用保留自己的业务 Parent 并导入框架 BOM，订单应用直接继承框架 Parent。分别在两个终端启动库存和订单服务。

```bash
java -jar docking-example/feign-starter-example/inventory/target/inventory-1.4.2.jar
```

```bash
java -jar docking-example/feign-starter-example/orders/target/orders-1.4.2.jar
```

若修改库存端口，还需在订单应用启动时传入 `--inventory.url=http://127.0.0.1:新端口`。

```bash
curl -i http://127.0.0.1:28081/orders/42
curl -i http://127.0.0.1:28081/orders/rejected
curl -i http://127.0.0.1:28081/orders/missing
```

第一条响应中 `code` 为字符串 `"0"`。用响应头的 `X-Trace-Id` 查找 `logs/orders.log` 和 `logs/inventory.log` 中对应的调用。第二条返回 409 和 `BUSINESS`，第三条返回 502 和 `HTTP`。订单日志分别记录库存服务的真实状态 200 和 404。
