# 第三方组件说明

CodeSentry 使用或依赖下列开源组件。组件版本以 `code/pom.xml`、各模块 `pom.xml`、`code/web/package.json` 及锁文件为准；版权和完整许可条款归其作者所有。下表列出主要直接依赖，完整传递依赖请查阅对应制品。

| 组件 | 用途 | 许可证（以制品元数据为准） |
| --- | --- | --- |
| Spring Boot / Spring Framework / Spring Security | 后端框架与安全 | Apache-2.0 |
| MyBatis-Plus | 数据访问 | Apache-2.0 |
| MySQL Connector/J | MySQL 驱动 | GPL-2.0 with Universal FOSS Exception（或商业许可） |
| Flyway | 数据库迁移 | Apache-2.0 |
| JJWT | JWT | Apache-2.0 |
| springdoc-openapi | OpenAPI / Swagger UI | Apache-2.0 |
| OpenPDF | PDF 报表 | LGPL-3.0 / MPL-2.0（以制品元数据为准） |
| Apache POI | Excel / Word 报表 | Apache-2.0 |
| Jackson | JSON 处理 | Apache-2.0 |
| Lombok | 编译期样板代码生成 | MIT |
| Vue / Vue Router / Pinia | 前端框架与状态管理 | MIT |
| Vite / TypeScript | 前端构建与类型检查 | MIT / Apache-2.0 |
| Arco Design Vue | UI 组件 | MIT |
| Axios | HTTP 客户端 | MIT |

如果你再分发本项目或修改后的版本，请同时保留相关第三方许可证和版权声明。若发现遗漏或版本变化，请提交 Issue 或 Pull Request。
