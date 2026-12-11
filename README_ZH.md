# Sentinel 控制台

## 配置

未设置后端变量时，现有指标存储行为保持默认。切换到 IoTDB Table 模型时，设置以下环境变量：

```bash
SENTINEL_METRICS_BACKEND=iotdb
SENTINEL_METRICS_DRIVER=org.apache.iotdb.jdbc.IoTDBDriver
SENTINEL_METRICS_JDBC_URL='jdbc:iotdb://127.0.0.1:6667/?sql_dialect=table'
SENTINEL_METRICS_USERNAME=root
SENTINEL_METRICS_PASSWORD=root
SENTINEL_METRICS_DATABASE=sentinel_metric
SENTINEL_METRICS_TABLE=sentinel_metric
SENTINEL_METRICS_VALIDATION_QUERY='SHOW DATABASES'
```

IoTDB JDBC 2.0.11 使用 Table 方言。控制台启动时会幂等创建数据库和表；表以 `app`、`resource` 为 TAG，指标值为 FIELD，Sentinel 指标时间映射到 IoTDB 内置 `time` 列。管理 API 的时间范围查询和最近一分钟资源排序由 IoTDB repository 提供。数据库和表名只接受字母、数字和下划线，并要求首字符为字母或下划线。

也可以先手动执行 [db/create_iotdb_table.sql](db/create_iotdb_table.sql)。运行账号须有建库、建表和读写权限，IoTDB 必须能为该库分配 DataRegion。IoTDB 模式共用 Spring JDBC 数据源配置；请勿同时把 `SENTINEL_METRICS_BACKEND` 设为其他值。

可选远端往返烟测：设置 `IOTDB_TEST_JDBC_URL` 为可访问的 IoTDB Table JDBC 地址后运行 `mvn -Dtest=IoTDBMetricsRepositoryRemoteSmokeTest test`。可用 `IOTDB_TEST_USERNAME` 和 `IOTDB_TEST_PASSWORD` 覆盖默认测试账号 `root/root`。测试使用随机数据库，结束后删除该数据库；未设置 JDBC 地址时用例会跳过。

## 0. 概述

Sentinel 控制台是流量控制、熔断降级规则统一配置和管理的入口，它为用户提供了机器自发现、簇点链路自发现、监控、规则配置等功能。在 Sentinel 控制台上，我们可以配置规则并实时查看流量控制效果。

## 1. 编译和启动

### 1.1 如何编译

使用如下命令将代码打包成一个 fat jar:

```bash
mvn clean package
```

### 1.2 如何启动

```bash
java -Dserver.port=8080 \
-Dcsp.sentinel.dashboard.server=localhost:8080 \
-Dproject.name=sentinel-dashboard \
-jar target/*.jar
```

上述命令中我们指定几个 JVM 参数，其中 `-Dserver.port=8080` 是 Spring Boot 的参数，
用于指定 Spring Boot 服务端启动端口为 `8080`。其余几个是 Sentinel 客户端的参数。

为便于演示，我们对控制台本身加入了流量控制功能，具体做法是引入 Sentinel 提供的 `CommonFilter` 这个 Servlet Filter。
上述 JVM 参数的含义是：

| 参数 | 作用 |
|--------|--------|
|`-Dcsp.sentinel.dashboard.server=localhost:8080`|向 Sentinel 接入端指定控制台的地址|
|`-Dproject.name=sentinel-dashboard`|向 Sentinel 指定应用名称，比如上面对应的应用名称就为 `sentinel-dashboard`|

全部的配置项可以参考 [启动配置项文档](https://github.com/alibaba/Sentinel/wiki/%E5%90%AF%E5%8A%A8%E9%85%8D%E7%BD%AE%E9%A1%B9)。

经过上述配置，控制台启动后会自动向自己发送心跳。程序启动后浏览器访问 `localhost:8080` 即可访问 Sentinel 控制台。

从 Sentinel 1.6.0 开始，Sentinel 控制台支持简单的**登录**功能，默认用户名和密码都是 `sentinel`。用户可以通过如下参数进行配置：

- `-Dsentinel.dashboard.auth.username=sentinel` 用于指定控制台的登录用户名为 `sentinel`；
- `-Dsentinel.dashboard.auth.password=123456` 用于指定控制台的登录密码为 `123456`；如果省略这两个参数，默认用户和密码均为 `sentinel`；
- `-Dserver.servlet.session.timeout=7200` 用于指定 Spring Boot 服务端 session 的过期时间，如 `7200` 表示 7200 秒；`60m` 表示 60 分钟，默认为 30 分钟；

## 2. 客户端接入

选择合适的方式接入 Sentinel，然后在应用启动时加入 JVM 参数 `-Dcsp.sentinel.dashboard.server=consoleIp:port` 指定控制台地址和端口。
确保客户端有访问量，**Sentinel 会在客户端首次调用的时候进行初始化，开始向控制台发送心跳包**，将客户端纳入到控制台的管辖之下。

客户端接入的详细步骤请参考 [Wiki 文档](https://github.com/alibaba/Sentinel/wiki/%E6%8E%A7%E5%88%B6%E5%8F%B0#3-%E5%AE%A2%E6%88%B7%E7%AB%AF%E6%8E%A5%E5%85%A5%E6%8E%A7%E5%88%B6%E5%8F%B0)。

## 3. 验证是否接入成功

客户端正确配置并启动后，会**在初次调用后**主动向控制台发送心跳包，汇报自己的存在；
控制台收到客户端心跳包之后，会在左侧导航栏中显示该客户端信息。如果控制台能够看到客户端的机器信息，则表明客户端接入成功了。

更多：[控制台功能介绍](./Sentinel_Dashboard_Feature.md)。

## 上游来源

本项目是 [`wenhao/sentinel-dashboard-tdengine`](https://github.com/wenhao/sentinel-dashboard-tdengine) 的 Apache IoTDB 对应实现，该上游是面向 TDengine 的可观测集成。上游仓未声明可复用的开源协议，因此本项目是面向 Apache IoTDB 独立编写的实现，仅参考上游的功能范围与行为，不含上游代码。
