import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/dashboard' },
    {
      path: '/dashboard',
      name: 'dashboard',
      component: () => import('../views/DashboardView.vue'),
      meta: { title: '总览' }
    },
    {
      path: '/lots',
      name: 'lots',
      component: () => import('../views/lot/LotListView.vue'),
      meta: { title: 'Lot 批次管理' }
    },
    {
      path: '/lots/:lotId',
      name: 'lot-detail',
      component: () => import('../views/lot/LotDetailView.vue'),
      meta: { title: 'Lot 详情' }
    },
    {
      path: '/modeling/products',
      name: 'products',
      component: () => import('../views/modeling/ProductView.vue'),
      meta: { title: '产品管理' }
    },
    {
      path: '/modeling/machines',
      name: 'machines',
      component: () => import('../views/modeling/MachineView.vue'),
      meta: { title: '机台管理' }
    },
    {
      path: '/modeling/machine-groups',
      name: 'machine-groups',
      component: () => import('../views/modeling/MachineGroupView.vue'),
      meta: { title: '机台组管理' }
    },
    {
      path: '/modeling/routes',
      name: 'routes',
      component: () => import('../views/modeling/RouteView.vue'),
      meta: { title: '工艺路线' }
    },
    {
      path: '/modeling/recipes',
      name: 'recipes',
      component: () => import('../views/modeling/RecipeView.vue'),
      meta: { title: '产品配方' }
    }
  ]
})

export default router
