import { createRouter, createWebHashHistory, type RouteRecordRaw } from 'vue-router';
import { useAuthStore } from '@/stores/auth';
import { hasToken } from '@/utils/auth-token';

declare module 'vue-router' {
  interface RouteMeta {
    title?: string;
    breadcrumb?: string[];
    public?: boolean;
    activeMenu?: string;
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/',
    component: () => import('@/layouts/ConsoleLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: '工作台', breadcrumb: ['工作台'], activeMenu: '/dashboard' }
      },
      {
        path: 'projects',
        name: 'projects',
        component: () => import('@/views/ProjectsView.vue'),
        meta: { title: '项目列表', breadcrumb: ['项目管理', '项目列表'], activeMenu: '/projects' }
      },
      {
        path: 'projects/:id',
        name: 'project-detail',
        component: () => import('@/views/ProjectDetailView.vue'),
        meta: { title: '项目详情', breadcrumb: ['项目管理', '项目列表', '项目详情'], activeMenu: '/projects' }
      },
      {
        path: 'repos',
        name: 'repos',
        component: () => import('@/views/ReposView.vue'),
        meta: { title: '仓库接入', breadcrumb: ['项目管理', '仓库接入'], activeMenu: '/repos' }
      },
      {
        path: 'tasks',
        name: 'tasks',
        component: () => import('@/views/TasksView.vue'),
        meta: { title: '扫描任务', breadcrumb: ['扫描任务', '任务列表'], activeMenu: '/tasks' }
      },
      {
        path: 'tasks/:id',
        name: 'task-detail',
        component: () => import('@/views/TaskDetailView.vue'),
        meta: { title: '任务详情', breadcrumb: ['扫描任务', '任务列表', '任务详情'], activeMenu: '/tasks' }
      },
      {
        path: 'issues',
        name: 'issues',
        component: () => import('@/views/IssuesView.vue'),
        meta: { title: '问题清单', breadcrumb: ['风险视图', '问题清单'], activeMenu: '/issues' }
      },
      {
        path: 'issues/:id',
        name: 'issue-detail',
        component: () => import('@/views/IssueDetailView.vue'),
        meta: { title: '问题详情', breadcrumb: ['风险视图', '问题清单', '问题详情'], activeMenu: '/issues' }
      },
      {
        path: 'gate',
        name: 'gate',
        component: () => import('@/views/GateView.vue'),
        meta: { title: '门禁判定', breadcrumb: ['扫描任务', '门禁判定'], activeMenu: '/gate' }
      },
      {
        path: 'board',
        name: 'board',
        component: () => import('@/views/BoardView.vue'),
        meta: { title: '风险看板', breadcrumb: ['风险视图', '风险看板'], activeMenu: '/board' }
      },
      {
        path: 'rules',
        name: 'rules',
        component: () => import('@/views/RulesView.vue'),
        meta: { title: '规则库', breadcrumb: ['规则中心', '规则库'], activeMenu: '/rules' }
      },
      {
        path: 'rule-sets',
        name: 'rule-sets',
        component: () => import('@/views/RuleSetsView.vue'),
        meta: { title: '规则集', breadcrumb: ['规则中心', '规则集'], activeMenu: '/rule-sets' }
      },
      {
        path: 'rules/custom',
        name: 'custom-rule',
        component: () => import('@/views/CustomRuleView.vue'),
        meta: { title: '自定义规则', breadcrumb: ['规则中心', '自定义规则'], activeMenu: '/rules/custom' }
      },
      {
        path: 'reports',
        name: 'reports',
        component: () => import('@/views/ReportsView.vue'),
        meta: { title: '报表中心', breadcrumb: ['报表中心', '报表列表'], activeMenu: '/reports' }
      },
      {
        path: 'reports/:id',
        name: 'report-preview',
        component: () => import('@/views/ReportPreviewView.vue'),
        meta: { title: '报表预览', breadcrumb: ['报表中心', '报表列表', '报表预览'], activeMenu: '/reports' }
      },
      {
        path: 'users',
        name: 'users',
        component: () => import('@/views/UsersView.vue'),
        meta: { title: '用户与角色', breadcrumb: ['系统管理', '用户与角色'], activeMenu: '/users' }
      },
      {
        path: 'notifications',
        name: 'notification-center',
        component: () => import('@/views/NotificationCenterView.vue'),
        meta: { title: '通知中心', breadcrumb: ['系统管理', '通知中心'], activeMenu: '/notifications' }
      },
      {
        path: 'audit',
        name: 'audit',
        component: () => import('@/views/AuditView.vue'),
        meta: { title: '审计日志', breadcrumb: ['系统管理', '审计日志'], activeMenu: '/audit' }
      },
      {
        path: 'ops',
        name: 'ops',
        component: () => import('@/views/OpsView.vue'),
        meta: { title: '运维监控', breadcrumb: ['系统管理', '运维监控'], activeMenu: '/ops' }
      },
      {
        path: 'offline',
        name: 'offline',
        component: () => import('@/views/OfflineView.vue'),
        meta: { title: '离线包与许可', breadcrumb: ['系统管理', '离线包与许可'], activeMenu: '/offline' }
      },
      {
        path: 'audit-results',
        name: 'audit-results',
        component: () => import('@/views/AuditResultsView.vue'),
        meta: { title: '结果审计', breadcrumb: ['系统管理', '结果审计'], activeMenu: '/audit-results' }
      },
      {
        path: 'result-exclusions',
        name: 'result-exclusions',
        component: () => import('@/views/ResultExclusionsView.vue'),
        meta: { title: '结果名单', breadcrumb: ['风险视图', '结果名单'], activeMenu: '/result-exclusions' }
      },
      {
        path: 'settings',
        name: 'settings',
        component: () => import('@/views/SettingsView.vue'),
        meta: { title: '系统设置', breadcrumb: ['系统管理', '系统设置'], activeMenu: '/settings' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/dashboard'
  }
];

const router = createRouter({
  // 后端以静态资源方式托管 dist，且未配置 SPA history fallback；
  // 使用 hash 路由保证直接访问 /#/issues/123 刷新时不会 404。
  history: createWebHashHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
});

router.beforeEach(async (to) => {
  if (to.meta.public) {
    if (to.path === '/login' && hasToken()) {
      return { path: '/dashboard' };
    }
    return true;
  }
  if (!hasToken()) {
    return { path: '/login', query: { redirect: to.fullPath } };
  }
  const auth = useAuthStore();
  if (!auth.user) {
    try {
      await auth.fetchMe();
    } catch {
      auth.reset();
      return { path: '/login', query: { redirect: to.fullPath } };
    }
  }
  return true;
});

router.afterEach((to) => {
  const base = import.meta.env.VITE_APP_TITLE || '码巡 CodeSentry';
  document.title = to.meta.title ? `${to.meta.title} · ${base}` : base;
});

export default router;
