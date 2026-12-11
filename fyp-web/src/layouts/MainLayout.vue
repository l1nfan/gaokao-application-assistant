<template>
  <el-container class="layout">
    <el-header class="header">
      <div class="brand">高考志愿辅助填报系统</div>
      <el-menu :default-active="activeMenu" mode="horizontal" router class="menu">
        <el-menu-item v-for="item in menus" :key="item.path" :index="item.path">
          {{ item.label }}
        </el-menu-item>
      </el-menu>
      <div class="user-area">
        <el-tag size="small" :type="roleTagType">{{ roleLabel }}</el-tag>
        <template v-if="auth.isLoggedIn">
          <span class="username">{{ auth.user?.username }}</span>
          <el-button link type="primary" @click="passwordVisible = true">修改密码</el-button>
          <el-button link type="primary" @click="onLogout">退出</el-button>
        </template>
        <template v-else>
          <el-button type="primary" size="small" @click="goLogin">登录</el-button>
          <el-button size="small" @click="goRegister">注册</el-button>
        </template>
      </div>
    </el-header>

    <el-main class="main">
      <el-alert v-if="notice" :title="notice" type="info" show-icon closable
                class="notice" @close="dismissNotice" />
      <router-view />
    </el-main>

    <el-dialog v-model="passwordVisible" title="修改密码" width="420px">
      <el-form :model="passwordForm" label-width="90px">
        <el-form-item label="原密码">
          <el-input v-model="passwordForm.oldPassword" type="password" show-password placeholder="请输入当前密码" />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="passwordForm.newPassword" type="password" show-password placeholder="6-32 位" />
        </el-form-item>
        <el-form-item label="确认新密码">
          <el-input v-model="passwordForm.confirmPassword" type="password" show-password placeholder="请再次输入新密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="passwordVisible = false">取消</el-button>
        <el-button type="primary" :loading="changingPassword" @click="onChangePassword">确认修改</el-button>
      </template>
    </el-dialog>
  </el-container>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import * as authApi from '../api/auth'
import { getNotice } from '../api/data'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const ROLE_LABEL = { STUDENT: '考生', PARENT: '家长', ADMIN: '管理员' }

// 各角色可见菜单：家长只读、考生可填报、管理员管后台
const MENUS = {
  STUDENT: [
    { path: '/student', label: '我的档案' },
    { path: '/universities', label: '院校查询' },
    { path: '/majors', label: '专业查询' },
    { path: '/scores', label: '录取检索' },
    { path: '/ranking', label: '一分一段' },
    { path: '/volunteer', label: '志愿填报' },
    { path: '/recommend', label: '智能推荐' },
    { path: '/plans', label: '方案评估' }
  ],
  PARENT: [
    { path: '/parent', label: '绑定的考生' },
    { path: '/universities', label: '院校查询' },
    { path: '/majors', label: '专业查询' },
    { path: '/scores', label: '录取检索' },
    { path: '/ranking', label: '一分一段' },
    { path: '/volunteer', label: '志愿填报' },
    { path: '/recommend', label: '智能推荐' },
    { path: '/plans', label: '方案评估' }
  ],
  ADMIN: [
    { path: '/admin', label: '管理后台' },
    { path: '/universities', label: '院校查询' },
    { path: '/majors', label: '专业查询' },
    { path: '/scores', label: '录取检索' },
    { path: '/ranking', label: '一分一段' },
    { path: '/check', label: '服务自检' }
  ],
  // 游客菜单：公共查询可直接用；志愿填报/推荐/方案评估点击后由路由守卫提示登录/注册
  GUEST: [
    { path: '/student', label: '我的档案' },
    { path: '/universities', label: '院校查询' },
    { path: '/majors', label: '专业查询' },
    { path: '/scores', label: '录取检索' },
    { path: '/ranking', label: '一分一段' },
    { path: '/volunteer', label: '志愿填报' },
    { path: '/recommend', label: '智能推荐' },
    { path: '/plans', label: '方案评估' }
  ]
}

const menus = computed(() => (auth.isLoggedIn ? MENUS[auth.role] : MENUS.GUEST) || [])
const roleLabel = computed(() => ROLE_LABEL[auth.role] || '游客')
const roleTagType = computed(() => ({ STUDENT: 'primary', PARENT: 'success', ADMIN: 'warning' }[auth.role] || 'info'))
const activeMenu = computed(() => {
  if (route.path.startsWith('/universities')) return '/universities'
  if (route.path.startsWith('/majors')) return '/majors'
  return route.path
})

const notice = ref('')
const passwordVisible = ref(false)
const changingPassword = ref(false)
const passwordForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })

async function loadNotice() {
  try {
    const data = await getNotice()
    const text = data?.notice || ''
    if (text && localStorage.getItem('dismissedNotice') !== text) {
      notice.value = text
    }
  } catch (e) {
    // 公告加载失败不影响页面使用
  }
}

function dismissNotice() {
  localStorage.setItem('dismissedNotice', notice.value)
  notice.value = ''
}

async function onChangePassword() {
  if (!passwordForm.oldPassword || !passwordForm.newPassword || !passwordForm.confirmPassword) {
    ElMessage.warning('请填写原密码、新密码和确认新密码')
    return
  }
  if (passwordForm.newPassword !== passwordForm.confirmPassword) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  changingPassword.value = true
  try {
    await authApi.changePassword({
      oldPassword: passwordForm.oldPassword,
      newPassword: passwordForm.newPassword
    })
    ElMessage.success('密码已修改，请使用新密码重新登录')
    passwordVisible.value = false
    await auth.logout()
    router.replace('/login')
  } finally {
    changingPassword.value = false
  }
}

async function onLogout() {
  await auth.logout()
  ElMessage.success('已退出登录')
  router.replace('/login')
}

function goLogin() {
  router.push({ path: '/login', query: { redirect: route.fullPath } })
}

function goRegister() {
  router.push({ path: '/login', query: { tab: 'register', redirect: route.fullPath } })
}

onMounted(() => {
  if (auth.isLoggedIn) {
    loadNotice()
  }
})
</script>

<style scoped>
.layout {
  height: 100vh;
}
.header {
  display: flex;
  align-items: center;
  gap: 24px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}
.brand {
  font-size: 16px;
  font-weight: 500;
  white-space: nowrap;
}
.menu {
  flex: 1;
  border-bottom: none;
}
.user-area {
  display: flex;
  align-items: center;
  gap: 10px;
}
.username {
  color: #606266;
  font-size: 14px;
}
.main {
  background: #f5f7fa;
  padding: 24px;
}
.notice {
  margin-bottom: 12px;
}
</style>
