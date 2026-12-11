import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import * as authApi from '../api/auth'

const TOKEN_KEY = 'token'
const USER_KEY = 'user'

export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem(TOKEN_KEY) || '')
  const user = ref(JSON.parse(localStorage.getItem(USER_KEY) || 'null'))

  const isLoggedIn = computed(() => !!token.value)
  const role = computed(() => user.value?.role || '')

  function save(t, u) {
    token.value = t
    user.value = u
    localStorage.setItem(TOKEN_KEY, t)
    localStorage.setItem(USER_KEY, JSON.stringify(u))
  }

  async function login(credentials) {
    const data = await authApi.login(credentials)
    save(data.token, data.user)
    return data.user
  }

  async function register(payload) {
    return authApi.register(payload)
  }

  async function refreshMe() {
    const me = await authApi.getMe()
    user.value = me
    localStorage.setItem(USER_KEY, JSON.stringify(me))
    return me
  }

  async function logout() {
    try {
      await authApi.logout()
    } catch (e) {
      // token 已失效时忽略
    }
    token.value = ''
    user.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  }

  return { token, user, isLoggedIn, role, login, register, refreshMe, logout, save }
})
