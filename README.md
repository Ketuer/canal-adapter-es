## 基本说明

本目录是 canal client-adapter 的 ES8/ES9 专用版本，只保留以下模块：

* `common`：适配器通用接口和工具
* `escore`：Elasticsearch 同步核心逻辑
* `es8x`：Elasticsearch 8.x/9.x adapter
* `launcher`：Spring Boot 启动器和 REST 管理接口

其他数据库/存储类型 adapter（如 HBase、RDB、Kudu、Phoenix、TableStore、ClickHouse）以及 ES6/ES7 adapter 已移除。

## 使用方式

使用构建好的`client-adapter.es8x-1.1.8-jar-with-dependencies.jar`插件直接替换掉Canal Adapter原本的即可，原本在ES8目录下写配置即可
