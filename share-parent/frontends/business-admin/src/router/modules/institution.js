import Layout from '@/pages/layouts/index.vue'

export default [
  {
    path: '/interview-ops',
    component: Layout,
    redirect: '/interview-ops/index',
    name: 'interviewOps',
    meta: { title: '面试与题库运营', icon: '&#xe60b;' },
    children: [
      {
        path: 'index',
        name: 'interviewOpsIndex',
        component: () => import('@/pages/interview-ops/index.vue'),
        meta: { title: '面试运营台' },
      },
    ],
  },
  {
    path: '/institution',
    component: Layout,
    redirect: '/institution/index',
    name: 'institution',
    meta: { title: '机构与督学', icon: '&#xe610;' },
    children: [
      {
        path: 'index',
        name: 'institutionIndex',
        component: () => import('@/pages/institution/index.vue'),
        meta: { title: '班级与督学' },
      },
    ],
  },
  {
    path: '/governance',
    component: Layout,
    redirect: '/governance/index',
    name: 'governance',
    meta: { title: '审核与合规', icon: '&#xe60f;' },
    children: [
      {
        path: 'index',
        name: 'governanceIndex',
        component: () => import('@/pages/governance/index.vue'),
        meta: { title: '审核与风控' },
      },
    ],
  },
  {
    path: '/commerce-bi',
    component: Layout,
    redirect: '/commerce-bi/index',
    name: 'commerceBi',
    meta: { title: '商业化与 BI', icon: '&#xe611;' },
    children: [
      {
        path: 'index',
        name: 'commerceBiIndex',
        component: () => import('@/pages/commerce-bi/index.vue'),
        meta: { title: 'BI 与财务' },
      },
    ],
  },
]
