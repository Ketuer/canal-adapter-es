## 基本说明

本目录是 canal client-adapter 的 ES8 专用版本，只保留以下模块：

* `common`：适配器通用接口和工具
* `escore`：Elasticsearch 同步核心逻辑
* `es8x`：Elasticsearch 8.x adapter
* `launcher`：Spring Boot 启动器和 REST 管理接口

其他数据库/存储类型 adapter（如 HBase、RDB、Kudu、Phoenix、TableStore、ClickHouse）以及 ES6/ES7 adapter 已移除。

## 构建

```bash
mvn clean package -DskipTests
```

构建完成后，launcher 的发布目录会包含：

```text
bin/
conf/
  application.yml
  es8/
logs/
plugin/
  client-adapter.es8x-*-jar-with-dependencies.jar
```

## 配置 ES8 Adapter

默认 `launcher/src/main/resources/application.yml` 中 `canalAdapters` 为空，避免在未配置 MySQL 源库和 ES8 地址时启动失败。启用 ES8 同步时，按需配置源库、Canal 实例和 ES8 连接：

```yaml
canal.conf:
  mode: tcp
  flatMessage: true
  consumerProperties:
    canal.tcp.server.host: 127.0.0.1:11111
    canal.tcp.batch.size: 500

  srcDataSources:
    defaultDS:
      url: jdbc:mysql://127.0.0.1:3306/mytest?useUnicode=true
      username: root
      password: 121212

  canalAdapters:
  - instance: example
    groups:
    - groupId: g1
      outerAdapters:
      - name: es8
        key: es8
        hosts: http://127.0.0.1:9200
        properties:
          security.ca.path:
          security.auth:
```

ES8 映射文件放在 `conf/es8/*.yml`。示例：

```yaml
dataSourceKey: defaultDS
destination: example
groupId: g1
outerAdapterKey: es8
esMapping:
  _index: mytest_user
  _id: _id
  sql: "select a.id as _id, a.name, a.role_id, b.role_name,
        a.c_time from user a
        left join role b on b.id=a.role_id"
  etlCondition: "where a.c_time>={}"
  commitBatch: 3000
```

## REST 接口

```bash
curl http://127.0.0.1:8081/destinations
curl http://127.0.0.1:8081/syncSwitch/example
curl http://127.0.0.1:8081/syncSwitch/example/off -X PUT
curl http://127.0.0.1:8081/etl/es8/mytest_user.yml -X POST -d "params=2018-10-21 00:00:00"
curl http://127.0.0.1:8081/count/es8/mytest_user.yml
```
