<div align="center">
  <h1>码巡 CodeSentry</h1>
  <p><strong>可本地部署的代码审查与静态安全扫描平台</strong></p>
  <p>仓库接入 → 扫描 → 问题闭环 → 质量门禁 → 报告 → 审计证据</p>
  <p>
    <a href="https://github.com/ydlixd/CodeSentry/releases/latest"><img src="https://img.shields.io/github/v/release/ydlixd/CodeSentry?style=flat-square&label=download" alt="Latest release"></a>
    <a href="https://github.com/ydlixd/CodeSentry/actions/workflows/ci.yml"><img src="https://github.com/ydlixd/CodeSentry/actions/workflows/ci.yml/badge.svg?branch=main" alt="CI"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue.svg" alt="License"></a>
    <img src="https://img.shields.io/badge/Java-17%2B-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 17+">
  </p>
  <p>
    <a href="#快速开始">快速开始</a> ·
    <a href="https://github.com/ydlixd/CodeSentry/releases/latest">下载安装包</a> ·
    <a href="docs/ARCHITECTURE.md">架构文档</a> ·
    <a href="#english">English</a>
  </p>
</div>

> 当前公开版本 **v1.0.0**。本仓库包含可运行的后端、前端、数据库迁移和内置规则，默认不包含任何真实客户数据或固定密钥。

## 项目简介

CodeSentry（码巡）把 **仓库接入、扫描调度、规则检测、问题闭环、门禁判定、报表导出、结果审计和名单管理** 串成一条可本地部署的代码审查工作流。

后端使用 Java 17 + Spring Boot，前端使用 Vue 3 + TypeScript，元数据保存在 MySQL 8；首次启动由 Flyway 自动建表和初始化，内置规则引擎可独立工作，也可选用本机 Semgrep 增强检测。

![CodeSentry 风险总览](docs/screenshots/dashboard.png)

<details>
<summary>更多界面截图：问题清单、登录页</summary>

![CodeSentry 问题清单](docs/screenshots/issues.png)

![CodeSentry 登录页](docs/screenshots/login.png)

</details>

## 核心能力

- **仓库接入**：Git 仓库或本地目录、凭证加密、分支同步、连通性测试、Webhook 接收。
- **扫描调度**：手动/提交触发、全量与增量、并发控制、超时取消、七阶段执行记录。
- **检测引擎**：`EngineAdapter` SPI、内置正则/关键字规则引擎、规则库与自定义规则、指纹去重、可选 Semgrep 适配器。
- **问题闭环**：状态机、指派、修复、复测、误报、豁免、结果级白/黑名单。
- **质量门禁**：阈值配置、PASS / BLOCK / WARN / NOT_READY 判定、阻断项明细和历史结果。
- **报表中心**：巡检/质量/审计三类报表，PDF、Excel、Word 三格式导出。
- **结果审计**：哈希链事件、时间线校验、证据包（ZIP + manifest + 签名）与校验。
- **控制台**：项目、仓库、任务、问题、门禁、规则、报表、审计、名单、用户、运维等页面，支持深浅色和主题色。

> 静态扫描和规则匹配存在误报/漏报，结果不能替代人工安全评审、渗透测试或合规审计。

## 技术栈

| 层级 | 技术 |
| --- | --- |
| 后端 | Java 17、Spring Boot 3.2.5、Spring Security 6、JWT、MyBatis-Plus 3.5.7、Flyway 10 |
| 数据库 | MySQL 8.x（开发/验证使用 8.4） |
| 检测 | 内置正则/关键字引擎、可选 Semgrep CLI、规则包与行业规则集 |
| 报表 | OpenPDF、Apache POI（PDF / Excel / Word） |
| 前端 | Vue 3、TypeScript、Vite 5、Pinia、Vue Router 4、Arco Design Vue |
| 测试 | JUnit 5、Mockito、Spring Boot Test；项目自带 PowerShell 端到端冒烟脚本 |

## 快速开始

### 1. 环境要求

- JDK 17 或更高版本
- Maven 3.9+（建议）
- Node.js 18+ 与 npm
- MySQL 8.x；可以使用 Docker Compose 启动
- 可选：Semgrep CLI（未安装时自动使用内置引擎）

### 2. 获取源码并配置环境

```bash
git clone https://github.com/ydlixd/CodeSentry.git
cd CodeSentry
cp .env.example .env
```

编辑 `.env`，至少设置 `DB_PASSWORD` 和 `MYSQL_ROOT_PASSWORD`。`.env` 已被 `.gitignore` 排除，**不要提交真实口令或密钥**。

### 3. 启动 MySQL

使用 Docker Compose：

```bash
docker compose up -d mysql
```

或者使用已有 MySQL：创建 `.env` 中对应的数据库和账号，Flyway 会在应用启动时自动建表。默认连接为 `127.0.0.1:3306/codesentry`，账号 `codesentry`。

### 4. 构建

```bash
(cd code/web && npm ci && npm run build)
(cd code && mvn -B clean package)
```

前端 `dist` 会被 Maven 打入 `codesentry-bootstrap` 可执行 JAR。后端测试位于 `code/codesentry-service/src/test`，`mvn package` 会执行它们。

### 5. 启动

Windows：

```bat
start.bat
```

Linux / macOS：

```bash
chmod +x start.sh
./start.sh
```

启动脚本会读取仓库根目录的 `.env`（如果存在），运行后访问：

- 控制台：<http://127.0.0.1:18081/>
- 健康检查：<http://127.0.0.1:18081/api/codesentry/v1/system/health>
- 接口文档：<http://127.0.0.1:18081/swagger-ui.html>

首次建库时，如果未设置 `CS_ADMIN_PASSWORD`，控制台会打印 `admin` 的随机初始口令；也可以在第一启动前通过环境变量指定。已有数据库不会重置管理员口令。

### 6. 配置可选能力

- **Semgrep**：安装后设置 `CS_SEMGREP_BINARY`，或保证 `semgrep` 在 `PATH` 中；未安装时自动回退内置引擎。
- **固定运行密钥**：生产部署建议显式设置 `CS_JWT_SECRET`、`CS_CREDENTIAL_KEY`；留空时由应用在本机数据目录生成并持久化随机密钥。
- **演示数据**：`CS_DEMO_DATA=false` 可关闭首次初始化的演示项目/仓库/任务。

完整变量和默认值见 [docs/CONFIGURATION.md](docs/CONFIGURATION.md)。

## 下载安装包

前往 [GitHub Releases](https://github.com/ydlixd/CodeSentry/releases) 下载 `CodeSentry-<版本>.zip`，并用同页的 `SHA256SUMS.txt` 校验。压缩包包含已构建的 JAR、启动脚本、容器配置、文档和许可证说明；运行时仍需本机 Java 17+ 与 MySQL 8.x。

## 项目结构

```text
CodeSentry/
├─ code/
│  ├─ codesentry-common/        公共类型、响应、错误码、工具与报表模型
│  ├─ codesentry-dao/           Flyway 迁移、实体、Mapper、内置规则与行业规则集
│  ├─ codesentry-engine-api/    检测引擎 SPI
│  ├─ codesentry-engine-worker/ 内置规则引擎、Semgrep 适配器与执行器
│  ├─ codesentry-report/        PDF / Excel / Word 渲染器
│  ├─ codesentry-service/       业务服务、初始化、密钥服务与测试
│  ├─ codesentry-api/           Controller、DTO、异常处理与 OpenAPI
│  ├─ codesentry-bootstrap/     启动类、安全配置、application.yml
│  ├─ scripts/                  启动与端到端冒烟脚本
│  └─ web/                      Vue 3 + TypeScript 前端
├─ docs/                        架构、配置与界面截图
├─ docker-compose.yml           本地 MySQL 8.4
├─ start.bat / start.sh         启动脚本
├─ .env.example                 配置示例
└─ .github/                     CI、Release 与 Issue 模板
```

## 开发与验证

```bash
# 后端单元测试与打包
(cd code && mvn test)
(cd code && mvn -B clean package)

# 前端类型检查与构建
(cd code/web && npm ci && npm run build)
```

启动后端后，可运行端到端冒烟：

```powershell
$env:CS_ADMIN_PASSWORD = "你的管理员口令"
pwsh -NoProfile -File code\scripts\smoke-test.ps1 -Base http://127.0.0.1:18081/api/codesentry/v1
```

开发前请阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，架构说明见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

## 安全与隐私

- 只扫描你有权审计的代码；扫描工作区、报表、证据包和数据库可能包含源码片段与敏感信息。
- 不要提交 `.env`、`data/`、密钥文件、数据库备份、真实客户数据或生产日志。
- 默认只允许本机 Vite 开发端口跨域；生产同源部署无需开放跨域，确需跨域时显式设置 `CS_ALLOWED_ORIGINS`。
- 离线许可/离线包是本地 HMAC 签名校验示例，不构成商业 DRM 或权利边界；默认密钥由本机生成。
- 发现安全漏洞请按 [SECURITY.md](SECURITY.md) 私下报告。

## 许可证

本项目采用 [Apache License 2.0](LICENSE)。可以自由使用、修改和分发，但需保留版权与许可证声明。第三方依赖说明见 [NOTICE](NOTICE) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 参与贡献

欢迎提交问题、测试、文档和通用规则改进。提交前请阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，并确保不包含任何真实客户信息、凭据或未获授权的规则包。

## English

**CodeSentry** is a self-hostable code review and static security scanning platform for R&D teams. It connects repositories, runs built-in regex/keyword rules or an optional Semgrep engine, tracks findings from assignment through retest, enforces quality gates, and produces PDF / Excel / Word reports plus verifiable audit evidence.

The repository includes a Java 17 / Spring Boot 3 backend, a Vue 3 console, MySQL 8 migrations, an Apache-2.0 license, and a v1.0.0 [release package](https://github.com/ydlixd/CodeSentry/releases/latest) with SHA256 checksums. See [Quick start](#快速开始) for setup with Docker-based MySQL; the UI and detailed documentation are currently in Chinese. Issues and contributions are welcome.
