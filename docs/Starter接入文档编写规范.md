# Starter 接入文档编写规范

新增 Starter 时，在[根 README](../README.md) 提供简短入口，在组件聚合目录的 `README.md` 维护完整接入指南。给已有 Starter 增加功能时，优先补充对应指南。只有能力范围、最小用法或链接发生变化时才同步调整首页。

## 根 README

首页面向使用框架的开发者。开头说明项目用途、已实现的功能和通用接入前提。开发阶段、路线图、历史复盘和 Agent 协作说明放在 `docs/`。

每个 Starter 用一个二级标题，按下面的模板填写。将占位内容替换为已验证的实际值，链接使用相对路径。

````markdown
## {组件名} Starter 接入指南

用一两句话说明解决的问题和组件特有的接入前提。

```xml
<dependency>
    <groupId>io.stronger</groupId>
    <artifactId>stronger-microservices-cloud-{模块名}-spring-boot-starter</artifactId>
</dependency>
```

用一小段说明注入哪个 Bean 或添加哪个注解，以及调用后如何确认生效。

{配置或典型场景}，见 [{组件名} Starter 接入指南](stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-{模块名}/README.md)。
````

## 组件接入指南

让读者从模块目录开始也能独立完成一次调用。按组件实际情况组织以下内容。

| 内容 | 写作要求 |
| --- | --- |
| 接入条件 | 说明环境、外部服务、Parent 或 BOM 的使用方式，以及应用应引入的 Starter 坐标。 |
| 最小示例 | 给出必要配置、一次完整调用和可观察的结果，如日志、返回值或缓存键。示例使用模拟数据。 |
| 使用边界 | 说明默认值、关闭方式、可替换的 Bean、异常行为和容易误用的场景。 |
| 验证方式 | 写明命令的执行目录、外部依赖、会读写的数据和预期结果，区分自动化测试与真实服务验证。 |

完整的 BOM、YAML、Java 示例和 API 表格集中在组件指南中。可参考 [Log Starter 的字段过滤示例](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-log/README.md) 和 [Redis Starter 的缓存与加锁示例](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-redis/README.md)。

## 可运行示例与命名

在 [docking-example](../docking-example/README.md) 下维护消费方示例，并在其 [聚合 POM](../docking-example/pom.xml) 注册模块。框架首页链接示例总览，组件指南链接对应的运行步骤与源码。

- 目录名与模块 `artifactId` 均用小写短名 `<能力名>-starter-example`，例如 `redis-starter-example`。单应用的 `spring.application.name` 同名。示例依赖仍使用框架实际发布的完整坐标。
- 多应用示例由同名聚合模块组织，内部按业务角色命名，例如 `feign-starter-example/orders` 和 `feign-starter-example/inventory`。各应用使用独立端口，业务包位于 `io.stronger` 之外。
- 每个示例提供 `requests.http`，在示例总览说明启动命令、外部依赖、模拟输入、预期响应、日志位置或数据清理方式。使用本机回环地址和独立测试数据。

## 提交前核对

- 从根 README 的链接能直接打开对应指南，链接目标已纳入版本管理。
- 依赖坐标与模块 POM、BOM 一致，配置默认值和示例方法与实现一致。
- 独立构建示例工程，按文档启动相关应用并执行示例请求，核对响应和副作用。
- 按指南验证最小示例，确认输出与描述一致。未验证的条件在交付时说明。
