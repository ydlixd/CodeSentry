# 配置说明

默认值位于 `code/codesentry-bootstrap/src/main/resources/application.yml`，推荐通过根目录 `.env` 或部署平台环境变量覆盖。启动脚本会加载根目录 `.env`。

## 1. 数据库

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_HOST` | `127.0.0.1` | MySQL 主机 |
| `DB_PORT` | `3306` | MySQL 端口 |
| `DB_NAME` | `codesentry` | 数据库名 |
| `DB_USERNAME` | `codesentry` | 数据库账号 |
| `DB_PASSWORD` | 空 | 数据库口令，**必须设置**；不要提交到 Git |
| `MYSQL_ROOT_PASSWORD` | 空 | 仅 Docker Compose 初始化 MySQL 时使用，必须设置 |

首次启动会由 Flyway 自动建表和写入基础字典/规则；已有数据库不会重复初始化。`docker-compose.yml` 提供本地 MySQL 8.4 示例。

## 2. 运行与密钥

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | `18081` | HTTP 端口 |
| `CS_JWT_SECRET` | 空 | JWT 签名密钥；留空时在 `CS_KEY_DIR` 生成并持久化随机密钥 |
| `CS_CREDENTIAL_KEY` | 空 | 仓库凭证加密与证据包/离线签名密钥；留空时本机随机生成 |
| `CS_KEY_DIR` | `./data/keys` | 自动生成密钥的保存目录 |
| `CS_ADMIN_PASSWORD` | 空 | 首次初始化管理员口令；留空时生成随机口令并打印 |
| `CS_DEMO_DATA` | `true` | 是否创建演示项目、仓库和任务 |
| `CS_DEMO_REPO_URL` | 当前工作目录 | 演示仓库的本地源码路径 |
| `CS_PROFILE` | `dev` | Spring profile |

生产环境建议显式设置 `CS_JWT_SECRET`、`CS_CREDENTIAL_KEY`（至少 32 字节）并妥善保护 `CS_KEY_DIR` 与数据库。不要在不同部署间复用示例密钥。

## 3. 跨域与前端

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `CS_ALLOWED_ORIGINS` | `http://127.0.0.1:5173,http://localhost:5173` | 允许跨域的前端来源，逗号分隔；同源部署无需开放跨域 |
| `VITE_API_BASE_URL` | `/api/codesentry/v1` | 前端 API 前缀 |
| `VITE_API_PROXY` | `http://127.0.0.1:18081` | Vite 开发代理目标 |
| `VITE_DEPLOY_MODE` | `offline` | 顶栏部署形态展示 |
| `VITE_DEV_HOST` | `127.0.0.1` | Vite 开发服务器监听地址 |

## 4. 扫描与引擎

| 变量/配置 | 默认值 | 说明 |
| --- | --- | --- |
| `CS_SEMGREP_BINARY` | `semgrep` | Semgrep CLI；未安装时自动回退内置引擎 |
| `codesentry.engine.runtime` | `all` | `all` / `auto` / `semgrep` / `builtin` |
| `codesentry.engine.max-concurrency` | `4` | 引擎并发 |
| `codesentry.engine.timeout-seconds` | `300` | 单次引擎超时 |
| `codesentry.engine.max-files` | `20000` | 单任务最多枚举文件 |
| `codesentry.scan.incremental.max-files` | `300` | 增量扫描文件上限 |
| `codesentry.scan.incremental.max-expand` | `200` | 一跳扩散上限 |
| `CODESENTRY_ENGINE_WORKSPACE` | `./data/workspace` | 扫描工作区（Spring 环境变量绑定） |
| `CODESENTRY_SCAN_ARTIFACT_DIR` | `./data/artifacts` | 源码包目录 |
| `CODESENTRY_REPORT_OUTPUT_DIR` | `./data/reports` | 报告输出目录 |

`codesentry.scan.default-excludes` 默认排除测试、固件、样例和规则库自身文件，避免把规则样例误报为业务漏洞；可在任务配置中覆盖。

## 5. 审计、报表与初始化

- 报表保留天数：`codesentry.report.retention-days`（默认 365）。
- 证据包导出有效期：`codesentry.audit.export-expire-hours`（默认 24）。
- 演示数据初始化：`codesentry.init.enabled`（默认 true）。
- 管理员用户名：`codesentry.init.admin-username`（默认 `admin`）。
- 离线许可/离线包是本地 HMAC 校验示例；默认使用本机随机 `CS_CREDENTIAL_KEY`，不是商业授权服务。

## 6. 配置示例

仓库根目录的 [`.env.example`](../.env.example) 提供最小配置清单。复制为 `.env` 后按需修改；`.env` 不会提交到 Git。
