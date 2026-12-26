# CodeSentry 后端与工程说明

本目录是 CodeSentry 的 Maven 多模块后端和 Vue 3 前端。项目整体介绍、截图与下载方式见仓库根目录 [README](../README.md)。

## 模块

| 模块 | 说明 |
| --- | --- |
| `codesentry-common` | 统一响应、错误码、枚举、安全上下文、工具与报表模型 |
| `codesentry-dao` | Flyway 迁移、实体、Mapper、内置规则与行业规则集 |
| `codesentry-engine-api` | 检测引擎 SPI |
| `codesentry-engine-worker` | 内置规则引擎、Semgrep 适配器与扫描执行 |
| `codesentry-report` | PDF / Excel / Word 渲染 |
| `codesentry-service` | 业务服务、初始化与运行密钥服务 |
| `codesentry-api` | REST Controller、DTO、异常处理与 OpenAPI |
| `codesentry-bootstrap` | 启动类、安全配置、静态资源与 `application.yml` |
| `web` | Vue 3 + TypeScript 控制台 |

## 构建

环境：JDK 17+、Maven 3.9+、Node.js 18+、MySQL 8.x。

```bash
# 在仓库根目录执行
(cd code/web && npm ci && npm run build)
(cd code && mvn -B clean package)
```

前端 `dist` 会由 Maven 打进 `codesentry-bootstrap` 的 JAR。数据库迁移位于 `codesentry-dao/src/main/resources/db/migration/`，首次启动由 Flyway 自动执行。

## 运行

在仓库根目录准备 `.env`（参考根目录 `.env.example`），然后：

```bash
./start.sh          # Linux / macOS
start.bat           # Windows
```

也可以手工运行：

```bash
cd code
java -Dfile.encoding=UTF-8 -jar codesentry-bootstrap/target/codesentry-server.jar
```

- 控制台：<http://127.0.0.1:18081/>
- 健康检查：<http://127.0.0.1:18081/api/codesentry/v1/system/health>
- OpenAPI：<http://127.0.0.1:18081/swagger-ui.html>

未设置 `CS_ADMIN_PASSWORD` 时，首次初始化会生成随机管理员口令并打印到启动日志。未设置 `CS_JWT_SECRET` / `CS_CREDENTIAL_KEY` 时，`SecurityKeyService` 会在 `CS_KEY_DIR` 生成并持久化随机密钥。生产环境建议显式注入这些变量。

## 测试与冒烟

```bash
cd code
mvn test
```

后端包含运行密钥服务单元测试。应用启动后可运行端到端冒烟：

```powershell
$env:CS_ADMIN_PASSWORD = "你的管理员口令"
pwsh -NoProfile -File code\scripts\smoke-test.ps1 -Base http://127.0.0.1:18081/api/codesentry/v1
```

冒烟脚本会创建扫描、问题操作、门禁、报表、审计证据包和结果名单测试数据，建议只在隔离数据库或演示环境中运行。

## 配置

常用环境变量：`DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USERNAME`、`DB_PASSWORD`、`SERVER_PORT`、`CS_ADMIN_PASSWORD`、`CS_JWT_SECRET`、`CS_CREDENTIAL_KEY`、`CS_KEY_DIR`、`CS_SEMGREP_BINARY`、`CS_ALLOWED_ORIGINS`。完整说明见 [docs/CONFIGURATION.md](../docs/CONFIGURATION.md)。

## 规则与扩展

内置规则与行业规则集位于 `codesentry-dao/src/main/resources/rules/`，数据库迁移中的种子规则位于 `db/migration/V2__dict.sql` 及后续校准脚本。公开基线规则包仅包含公开来源（OWASP/CWE 常见项）标准规则和项目自写规则，不包含企业私有技能包。新增规则时请提供可验证的依据、适用范围、严重级别和修复建议，并避免提交未获授权的第三方规则包。

检测引擎通过 `EngineAdapter` SPI 扩展；内置引擎无需外部依赖，Semgrep 适配器在二进制不可用时自动回退。
