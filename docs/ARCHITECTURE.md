# 架构说明

## 1. 总览

CodeSentry 是一个单体部署的代码审查平台：Vue 3 控制台通过 REST API 访问 Spring Boot 后端，后端使用 MySQL 8 保存项目、仓库、任务、问题、门禁、报表和审计数据；扫描工作区、报告与证据包保存在本机数据目录。

```mermaid
flowchart LR
  U[Vue 3 控制台] -->|/api/codesentry/v1| A[Spring Boot API]
  A --> IAM[认证 / 权限 / JWT]
  A --> ACC[项目 / 仓库 / 凭证]
  A --> SCH[扫描任务 / 执行记录]
  SCH --> ENG[内置规则引擎 / 可选 Semgrep]
  SCH --> DB[(MySQL 8)]
  ENG --> ISS[问题 / 指纹 / 增量]
  ISS --> GATE[门禁判定]
  ISS --> RPT[PDF / Excel / Word 报表]
  ISS --> AUD[审计哈希链 / 证据包]
  A --> RUL[规则库 / 规则集]
```

## 2. 后端模块

| 模块 | 职责 |
| --- | --- |
| `codesentry-common` | 统一响应、错误码、枚举、安全上下文、工具与报表模型 |
| `codesentry-dao` | Flyway 迁移、实体、Mapper、内置规则与行业规则集 |
| `codesentry-engine-api` | 检测引擎 SPI：EngineAdapter、ScanContext、Finding |
| `codesentry-engine-worker` | 内置正则/关键字引擎、Semgrep 适配器、扫描执行 |
| `codesentry-report` | PDF / Excel / Word 渲染器 |
| `codesentry-service` | IAM、仓库、调度、检测、问题、门禁、规则、治理、报表、审计、资源、通知、运维 |
| `codesentry-api` | Controller、DTO、全局异常处理、OpenAPI |
| `codesentry-bootstrap` | 启动类、安全配置、静态资源与 `application.yml` |

## 3. 扫描流水线

扫描执行记录按阶段展示：`PULL → PARSE → LANGUAGE → ENGINE → NORMALIZE → GATE → REPORT`。

1. **PULL**：准备本地源码目录或克隆/更新 Git 仓库。
2. **PARSE / LANGUAGE**：枚举文件、过滤二进制/依赖/测试路径，识别语言。
3. **ENGINE**：调用内置引擎；安装 Semgrep 时可并行执行正则/关键字规则与度量规则，按规则、文件和起始行去重。
4. **NORMALIZE**：生成问题指纹、去重、写入问题与增量事件。
5. **GATE / REPORT**：按门禁配置判定，写入报表和审计材料。

增量扫描会优先使用同一仓库上次成功执行的提交作为 base，计算变更文件，并做有限的一跳类/函数扩散和数据流反向关联；删除文件对应的历史问题会自动关单。

## 4. 数据与运行文件

- MySQL：业务表由 Flyway `V1`–`V14` 自动创建，包含分区问题表、索引和规则校准数据。
- 工作区：默认 `./data/workspace`，保存扫描工作副本。
- 报表与证据包：默认 `./data/reports` 等目录。
- 密钥：`CS_JWT_SECRET`、`CS_CREDENTIAL_KEY` 未配置时，由 `SecurityKeyService` 在 `./data/keys` 生成并持久化随机密钥。

`data/` 与 `.env` 已被 `.gitignore` 排除。备份或迁移时应同时保留数据库和密钥文件，否则历史仓库凭证、已签发令牌和离线签名会失效。

## 5. 安全设计

- 无状态 JWT 认证；接口按角色与项目数据范围校验。
- 仓库凭证使用 AES-GCM 加密，列表只返回掩码。
- 证据包使用哈希链和 HMAC 签名；离线许可/离线包使用本地 HMAC 校验。
- 默认只允许本机 Vite 开发端口跨域，支持通过 `CS_ALLOWED_ORIGINS` 收紧或扩展。
- 首次初始化不写入固定管理员口令；未配置时生成随机口令并打印。

## 6. 前端

前端为 Vue 3 + TypeScript 单页应用，使用 Pinia 管理登录态、主题和偏好，路由守卫校验登录。生产构建由 Maven 打入后端 JAR 的 `static/`，因此单 JAR 即可提供 API 和控制台。
