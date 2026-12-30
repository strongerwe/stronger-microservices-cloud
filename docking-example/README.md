# Starter 对接示例

这里的应用从业务项目的角度接入 Starter。选择一个示例即可运行，只有 Redis 示例需要额外服务。所有应用默认仅监听 `127.0.0.1`。

| 示例 | 默认端口 | 观察什么 | HTTP 请求 |
| --- | --- | --- | --- |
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

示例目录和 Maven `artifactId` 统一采用 `<能力名>-starter-example`。同一示例涉及多个应用时，按业务角色命名子目录，如 `orders` 和 `inventory`。框架依赖使用完整坐标。示例应用的版本为 `1.4.2`，独立于框架版本。

如需更换端口，在启动命令后添加 `--server.port=新端口`，同时调整请求地址。日志相对于应用的启动目录写入。验证完成后，在启动应用的终端按 Ctrl+C 停止。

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
