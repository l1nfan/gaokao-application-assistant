<template>
  <div class="login-page">
    <el-card class="login-card">
      <template #header>
        <div class="card-title">高考志愿辅助填报系统</div>
      </template>

      <el-tabs v-model="activeTab">
        <!-- 登录 -->
        <el-tab-pane label="登录" name="login">
          <el-form :model="loginForm" label-width="70px" @submit.prevent="onLogin">
            <el-form-item label="用户名">
              <el-input v-model="loginForm.username" placeholder="请输入用户名" />
            </el-form-item>
            <el-form-item label="密码">
              <el-input v-model="loginForm.password" type="password" show-password placeholder="请输入密码" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="loading" style="width: 100%" @click="onLogin">登录</el-button>
            </el-form-item>
          </el-form>
          <div v-if="isDev" class="hint">{{ devAdminHint }}</div>
        </el-tab-pane>

        <!-- 注册 -->
        <el-tab-pane label="注册" name="register">
          <el-form :model="regForm" label-width="70px">
            <el-form-item label="用户名">
              <el-input v-model="regForm.username" placeholder="3-20 位字母、数字或下划线" />
            </el-form-item>
            <el-form-item label="密码">
              <el-input v-model="regForm.password" type="password" show-password placeholder="6-32 位" />
            </el-form-item>
            <el-form-item label="确认密码">
              <el-input v-model="regForm.confirmPassword" type="password" show-password placeholder="请再次输入密码" />
            </el-form-item>
            <el-form-item label="角色">
              <el-radio-group v-model="regForm.role">
                <el-radio value="STUDENT">考生</el-radio>
                <el-radio value="PARENT">家长</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="手机号">
              <el-input v-model="regForm.phone" placeholder="选填，用于找回密码" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="loading" style="width: 100%" @click="onRegister">注册</el-button>
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <!-- 找回密码 -->
        <el-tab-pane label="找回密码" name="reset">
          <el-form :model="resetForm" label-width="80px">
            <el-form-item label="账号">
              <el-input v-model="resetForm.account" placeholder="注册时填写的手机号或邮箱" />
            </el-form-item>
            <el-form-item label="验证码">
              <div class="captcha-row">
                <el-input v-model="resetForm.code" placeholder="6 位数字" />
                <el-button :loading="sending" @click="onSendCaptcha">获取验证码</el-button>
              </div>
            </el-form-item>
            <el-form-item label="新密码">
              <el-input v-model="resetForm.newPassword" type="password" show-password placeholder="6-32 位" />
            </el-form-item>
            <el-form-item label="确认密码">
              <el-input v-model="resetForm.confirmPassword" type="password" show-password placeholder="请再次输入新密码" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="loading" style="width: 100%" @click="onReset">重置密码</el-button>
            </el-form-item>
          </el-form>
          <div class="hint">演示环境：验证码会直接显示在页面上</div>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import * as authApi from '../api/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const activeTab = ref(route.query.tab === 'register' ? 'register' : 'login')
const loading = ref(false)
const sending = ref(false)
// 初始管理员账号提示只在开发环境展示，生产构建时该文案会被常量折叠剔除
const isDev = import.meta.env.DEV
const devAdminHint = import.meta.env.DEV ? '初始管理员账号：admin / admin123' : ''

const loginForm = reactive({ username: '', password: '' })
const regForm = reactive({ username: '', password: '', confirmPassword: '', role: 'STUDENT', phone: '' })
const resetForm = reactive({ account: '', code: '', newPassword: '', confirmPassword: '' })

const ROLE_HOME = {
  STUDENT: '/student',
  PARENT: '/parent',
  ADMIN: '/admin'
}

async function onLogin() {
  if (!loginForm.username || !loginForm.password) {
    ElMessage.warning('请填写用户名和密码')
    return
  }
  loading.value = true
  try {
    const user = await auth.login({ ...loginForm })
    ElMessage.success('登录成功')
    // 仅允许站内路径回跳，避免 login?redirect=外部地址 造成开放重定向
    const redirect = route.query.redirect
    const target = (typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//'))
      ? redirect
      : (ROLE_HOME[user.role] || '/')
    router.replace(target)
  } finally {
    loading.value = false
  }
}

async function onRegister() {
  if (!regForm.username || !regForm.password || !regForm.confirmPassword) {
    ElMessage.warning('请填写用户名、密码和确认密码')
    return
  }
  if (regForm.password.length < 6 || regForm.password.length > 32) {
    ElMessage.warning('密码长度需在 6-32 位之间')
    return
  }
  if (regForm.password !== regForm.confirmPassword) {
    ElMessage.warning('两次输入的密码不一致，请重新输入')
    return
  }
  loading.value = true
  try {
    const { confirmPassword, ...payload } = regForm
    await auth.register(payload)
    ElMessage.success('注册成功，请登录')
    loginForm.username = regForm.username
    loginForm.password = ''
    regForm.password = ''
    regForm.confirmPassword = ''
    activeTab.value = 'login'
  } finally {
    loading.value = false
  }
}

async function onSendCaptcha() {
  if (!resetForm.account) {
    ElMessage.warning('请先填写账号（手机号或邮箱）')
    return
  }
  sending.value = true
  try {
    const data = await authApi.sendCaptcha(resetForm.account)
    if (data.mock) {
      resetForm.code = data.code
      ElMessage.success(`演示模式，验证码已填入：${data.code}（${data.expireSeconds} 秒内有效）`)
    } else {
      ElMessage.success('验证码已发送')
    }
  } finally {
    sending.value = false
  }
}

async function onReset() {
  if (!resetForm.account || !resetForm.code || !resetForm.newPassword || !resetForm.confirmPassword) {
    ElMessage.warning('请填写账号、验证码、新密码和确认密码')
    return
  }
  if (resetForm.newPassword !== resetForm.confirmPassword) {
    ElMessage.warning('两次输入的新密码不一致，请重新输入')
    return
  }
  loading.value = true
  try {
    await authApi.resetPassword({
      account: resetForm.account,
      code: resetForm.code,
      newPassword: resetForm.newPassword
    })
    ElMessage.success('密码已重置，请用新密码登录')
    loginForm.username = ''
    resetForm.newPassword = ''
    resetForm.confirmPassword = ''
    resetForm.code = ''
    activeTab.value = 'login'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f5f7fa;
}
.login-card {
  width: 420px;
}
.card-title {
  font-size: 18px;
  font-weight: 500;
  text-align: center;
}
.captcha-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
.hint {
  color: #909399;
  font-size: 12px;
  text-align: center;
}
</style>
