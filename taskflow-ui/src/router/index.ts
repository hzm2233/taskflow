import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layouts/MainLayout.vue'

/**
 * 布局路由：MainLayout 提供侧边栏/Header，业务页面作为 children 懒加载。
 */
const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      component: MainLayout,
      children: [
        {
          path: '',
          name: 'dashboard',
          component: () => import('../views/DashboardView.vue'),
          meta: { title: '仪表盘' }
        },
        {
          path: 'jobs',
          name: 'jobs',
          component: () => import('../views/JobListView.vue'),
          meta: { title: '任务管理' }
        },
        {
          path: 'executions',
          name: 'executions',
          component: () => import('../views/ExecutionListView.vue'),
          meta: { title: '执行记录' }
        },
        {
          path: 'workers',
          name: 'workers',
          component: () => import('../views/WorkerListView.vue'),
          meta: { title: 'Worker 节点' }
        },
        {
          path: 'dlq',
          name: 'dlq',
          component: () => import('../views/DlqListView.vue'),
          meta: { title: '死信队列' }
        }
      ]
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: '/'
    }
  ]
})

export default router
