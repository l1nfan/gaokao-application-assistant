import { ElMessageBox } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

/**
 * 游客点击需要登录的功能时统一提示：
 * 左侧“取消”留在当前页，右侧“去登录”才跳转登录页（携带 redirect 回跳）。
 */
export function useLoginGate() {
  const auth = useAuthStore()
  const router = useRouter()
  const route = useRoute()

  async function ensureLogin(message = '登录后才能使用该功能') {
    if (auth.isLoggedIn) {
      return true
    }
    try {
      await ElMessageBox.confirm(message, '需要登录', {
        confirmButtonText: '去登录',
        cancelButtonText: '取消',
        type: 'info',
        closeOnClickModal: false,
        distinguishCancelAndClose: true
      })
    } catch (e) {
      // 取消或关闭弹窗：留在当前页
      return false
    }
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return false
  }

  return { ensureLogin }
}
