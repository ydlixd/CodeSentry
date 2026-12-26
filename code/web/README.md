# CodeSentry 前端控制台

Vue 3 + TypeScript + Vite 5 + Pinia + Vue Router + Arco Design Vue 实现的 CodeSentry 控制台，对接 `/api/codesentry/v1` 后端接口。

## 开发

```bash
cd code/web
npm ci
npm run dev      # http://127.0.0.1:5173，/api 代理到 127.0.0.1:18081
```

默认只监听回环地址。需要从其他主机调试时显式设置 `VITE_DEV_HOST`，并自行确认网络访问控制。

## 构建

```bash
npm run build       # vue-tsc --noEmit && vite build，产物在 dist/
npm run preview     # 预览构建产物
```

生产构建产物由 Maven 自动打入后端 JAR，单 JAR 即可同源提供 API 和控制台。

## 环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `/api/codesentry/v1` | API 前缀 |
| `VITE_API_PROXY` | `http://127.0.0.1:18081` | Vite 开发代理目标 |
| `VITE_DEPLOY_MODE` | `offline` | 顶栏部署形态展示 |
| `VITE_DEV_HOST` | `127.0.0.1` | Vite 开发服务器监听地址 |

## 目录

```text
src/
├─ api/          axios 实例（令牌、401 刷新、错误提示、blob 下载）与按域接口
├─ stores/       登录态、主题、偏好与部署形态
├─ router/       路由与登录守卫
├─ layouts/      侧栏、顶栏、时钟、通知与用户菜单
├─ components/   表格、筛选、图表、代码块、状态标签等
├─ views/        工作台、项目、仓库、任务、问题、门禁、规则、报表、审计等
├─ styles/       浅色/深色令牌与页面样式
└─ utils/        枚举、格式化、代码高亮、令牌存取
```

登录页不再预填账号或口令；管理员初始口令由后端首次初始化时随机生成并打印。
