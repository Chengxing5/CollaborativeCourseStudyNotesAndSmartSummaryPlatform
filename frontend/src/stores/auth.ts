import { defineStore } from 'pinia'
import { authApi } from '@/api'
import { clearTokens, setTokens } from '@/api/http'
import type { User } from '@/types'

function loadUser(): User | null {
  try {
    const raw = localStorage.getItem('currentUser')
    return raw ? (JSON.parse(raw) as User) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', {
  state: () => ({
    user: loadUser(),
    loading: false,
  }),
  getters: {
    isLoggedIn: (state) => Boolean(state.user) || Boolean(localStorage.getItem('accessToken')),
    isAdmin: (state) => state.user?.role === 'ADMIN',
  },
  actions: {
    persist(pair: { accessToken: string; refreshToken: string; user: User }) {
      setTokens(pair.accessToken, pair.refreshToken)
      localStorage.setItem('currentUser', JSON.stringify(pair.user))
      this.user = pair.user
    },
    async login(email: string, password: string) {
      this.loading = true
      try {
        const pair = await authApi.login(email, password)
        this.persist(pair)
        return pair.user
      } finally {
        this.loading = false
      }
    },
    async register(email: string, password: string, nickname: string) {
      this.loading = true
      try {
        const pair = await authApi.register(email, password, nickname)
        this.persist(pair)
        return pair.user
      } finally {
        this.loading = false
      }
    },
    async fetchMe() {
      try {
        const user = await authApi.me()
        this.user = user
        localStorage.setItem('currentUser', JSON.stringify(user))
      } catch {
        this.logout()
      }
    },
    logout() {
      clearTokens()
      this.user = null
    },
  },
})
