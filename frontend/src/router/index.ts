import { createRouter, createWebHistory } from 'vue-router'
import { getAccessToken } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue'), meta: { public: true } },
    { path: '/register', name: 'register', component: () => import('@/views/RegisterView.vue'), meta: { public: true } },
    {
      path: '/',
      component: () => import('@/layouts/AppLayout.vue'),
      children: [
        { path: '', redirect: '/courses' },
        { path: 'courses', name: 'courses', component: () => import('@/views/CourseListView.vue') },
        { path: 'courses/:id', name: 'course', component: () => import('@/views/CourseDetailView.vue') },
        { path: 'notes/:id', name: 'note', component: () => import('@/views/NoteEditorView.vue') },
        { path: 'search', name: 'search', component: () => import('@/views/SearchView.vue') },
        { path: 'favorites', name: 'favorites', component: () => import('@/views/FavoritesView.vue') },
        { path: 'notifications', name: 'notifications', component: () => import('@/views/NotificationsView.vue') },
        { path: 'stats', name: 'stats', component: () => import('@/views/StatsView.vue') },
        { path: 'profile', name: 'profile', component: () => import('@/views/ProfileView.vue') },
        {
          path: 'admin',
          name: 'admin',
          component: () => import('@/views/AdminView.vue'),
          meta: { admin: true },
        },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/courses' },
  ],
})

router.beforeEach(async (to) => {
  if (to.meta.public) {
    return true
  }
  if (!getAccessToken()) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  const auth = useAuthStore()
  if (!auth.user) {
    await auth.fetchMe()
  }
  if (to.meta.admin && !auth.isAdmin) {
    return { name: 'courses' }
  }
  return true
})

export default router
