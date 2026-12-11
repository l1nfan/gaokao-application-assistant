<template>
  <div>
    <el-card v-if="!auth.isLoggedIn" class="guest-card">
      <el-result icon="info" title="游客登录"
                 sub-title="当前为游客浏览模式，登录或注册后可创建考生档案、保存志愿方案并使用智能推荐。">
        <template #extra>
          <el-button type="primary" @click="goLogin">登录</el-button>
          <el-button @click="goRegister">注册新账号</el-button>
        </template>
      </el-result>
      <div class="guest-tip">
        游客可以查看院校、专业、录取分数和一分一段数据；志愿填报、智能推荐、方案评估需要登录后使用。
      </div>
    </el-card>

    <template v-else>
    <el-row :gutter="16">
    <el-col :span="14">
      <el-card>
        <template #header>考生档案</template>
        <el-form :model="form" label-width="90px">
          <el-form-item label="姓名">
            <el-input v-model="form.realName" placeholder="请输入姓名" />
          </el-form-item>
          <el-form-item label="高考省份">
            <el-select v-model="form.province" placeholder="请选择省份" style="width: 100%">
              <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
            </el-select>
          </el-form-item>
          <el-form-item label="高考年份">
            <el-input-number v-model="form.examYear" :min="2022" :max="2030" />
          </el-form-item>
          <el-form-item label="科类">
            <el-select v-model="form.category" placeholder="请选择科类" style="width: 100%">
              <el-option label="物理类" value="物理类" />
              <el-option label="历史类" value="历史类" />
              <el-option label="综合" value="综合" />
              <el-option label="理科" value="理科" />
              <el-option label="文科" value="文科" />
            </el-select>
          </el-form-item>
          <el-form-item label="选考科目">
            <el-input v-model="form.subjectChoice" placeholder="如：物理+化学+生物" />
          </el-form-item>
          <el-form-item label="高考分数">
            <el-input-number v-model="form.score" :min="0" :max="750" />
          </el-form-item>
          <el-form-item label="全省位次">
            <el-input-number v-model="form.rankNo" :min="1" />
          </el-form-item>
          <el-form-item label="目标批次">
            <el-input v-model="form.targetBatch" placeholder="如：本科批" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="saving" @click="onSave">保存档案</el-button>
          </el-form-item>
        </el-form>
      </el-card>
    </el-col>

    <el-col :span="10">
      <el-card>
        <template #header>家长绑定</template>
        <p class="tip">把邀请码发给家长，家长在"绑定的考生"页面输入即可查看你的档案与志愿方案（只读）。</p>
        <div class="code-box">
          <span class="code">{{ inviteCode || '——' }}</span>
          <el-button size="small" @click="copyInviteCode">复制</el-button>
          <el-button size="small" type="warning" plain @click="regenerateInviteCode">重新生成</el-button>
        </div>
        <p class="tip">重新生成后旧邀请码立即失效，已绑定的家长不受影响。</p>
      </el-card>

      <el-card style="margin-top: 16px">
        <template #header>账号安全</template>
        <p class="tip">登录后可直接修改密码；忘记原密码请到登录页使用“找回密码”。</p>
        <el-button type="primary" plain @click="openChangePassword">修改密码</el-button>
      </el-card>
    </el-col>
    </el-row>

    <el-row :gutter="16" style="margin-top: 16px">
      <el-col :span="24">
        <el-card>
          <template #header>
            家庭偏好问卷（可选，推荐时自动应用）
          </template>
          <el-alert type="info" :closable="false" show-icon
                    title="填写后，智能推荐会在未手动指定地域/专业时优先按家庭偏好过滤；手动选择的筛选条件优先级更高。" />
          <el-form :model="form" label-width="110px" style="margin-top: 12px">
            <el-form-item label="意向省份">
              <el-select v-model="form.preferredProvinces" multiple filterable clearable
                         placeholder="可多选，如：广东、江苏、浙江" style="width: 100%">
                <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
              </el-select>
            </el-form-item>
            <el-form-item label="意向专业">
              <el-input v-model="form.preferredMajors" placeholder="多个专业用逗号分隔，如：计算机、软件工程、电子信息" />
            </el-form-item>
            <el-form-item label="意向城市">
              <el-input v-model="form.preferredCities" placeholder="可选，多个城市用逗号分隔，如：广州、深圳、杭州" />
            </el-form-item>
            <el-form-item label="学费上限">
              <el-input-number v-model="form.maxTuition" :min="0" :max="1000000" :step="1000" controls-position="right" style="width: 180px" />
              <span class="tip-inline">元/年（仅作为家庭偏好记录，不作为硬过滤）</span>
            </el-form-item>
            <el-form-item label="补充说明">
              <el-input v-model="form.preferenceNote" maxlength="255" show-word-limit placeholder="如：优先省内、希望读研深造、可接受中外合作等" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="saving" @click="onSave">保存档案与偏好</el-button>
            </el-form-item>
          </el-form>
        </el-card>
      </el-col>
    </el-row>
    </template>

    <el-dialog v-model="passwordVisible" title="修改密码" width="420px">
      <el-form :model="passwordForm" label-width="90px">
        <el-form-item label="原密码">
          <el-input v-model="passwordForm.oldPassword" type="password" show-password />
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
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as authApi from '../api/auth'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const auth = useAuthStore()

const provinces = ['北京', '天津', '河北', '山西', '内蒙古', '辽宁', '吉林', '黑龙江', '上海', '江苏', '浙江', '安徽',
  '福建', '江西', '山东', '河南', '湖北', '湖南', '广东', '广西', '海南', '重庆', '四川', '贵州', '云南',
  '西藏', '陕西', '甘肃', '青海', '宁夏', '新疆']

const form = reactive({
  realName: '',
  province: '',
  examYear: 2026,
  category: '',
  subjectChoice: '',
  score: null,
  rankNo: null,
  targetBatch: '',
  preferredProvinces: [],
  preferredMajors: '',
  preferredCities: '',
  maxTuition: null,
  preferenceNote: ''
})
const inviteCode = ref('')
const saving = ref(false)
const passwordVisible = ref(false)
const changingPassword = ref(false)
const passwordForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })

async function loadProfile() {
  if (!auth.isLoggedIn) {
    return
  }
  const data = await authApi.getMyProfile()
  Object.assign(form, {
    realName: data.realName ?? '',
    province: data.province ?? '',
    examYear: data.examYear ?? 2026,
    category: data.category ?? '',
    subjectChoice: data.subjectChoice ?? '',
    score: data.score ?? null,
    rankNo: data.rankNo ?? null,
    targetBatch: data.targetBatch ?? '',
    preferredProvinces: (data.preferredProvinces || '').split(/[,，、]/).map((s) => s.trim()).filter(Boolean),
    preferredMajors: data.preferredMajors ?? '',
    preferredCities: data.preferredCities ?? '',
    maxTuition: data.maxTuition ?? null,
    preferenceNote: data.preferenceNote ?? ''
  })
  inviteCode.value = data.inviteCode ?? ''
}

async function copyInviteCode() {
  if (!inviteCode.value) {
    ElMessage.warning('邀请码为空，请先刷新')
    return
  }
  try {
    await navigator.clipboard.writeText(inviteCode.value)
    ElMessage.success('邀请码已复制')
  } catch (e) {
    ElMessage.warning('复制失败，请手动选择邀请码复制')
  }
}

async function regenerateInviteCode() {
  try {
    await ElMessageBox.confirm('重新生成后旧邀请码立即失效（已绑定的家长不受影响），确定重新生成吗？',
      '重新生成邀请码', { type: 'warning', confirmButtonText: '重新生成', cancelButtonText: '取消' })
  } catch (e) {
    return
  }
  inviteCode.value = await authApi.refreshInviteCode()
  ElMessage.success('邀请码已更新')
}

async function onSave() {
  saving.value = true
  try {
    const payload = {
      ...form,
      preferredProvinces: (form.preferredProvinces || []).join(','),
      preferredMajors: form.preferredMajors || '',
      preferredCities: form.preferredCities || '',
      maxTuition: form.maxTuition ?? null,
      preferenceNote: form.preferenceNote || ''
    }
    const data = await authApi.updateMyProfile(payload)
    inviteCode.value = data?.inviteCode ?? inviteCode.value
    ElMessage.success('档案与家庭偏好已保存')
  } finally {
    saving.value = false
  }
}

function openChangePassword() {
  passwordForm.oldPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  passwordVisible.value = true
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
    ElMessage.success('密码已修改，请重新登录')
    passwordVisible.value = false
    await auth.logout()
    router.replace('/login')
  } finally {
    changingPassword.value = false
  }
}

function goLogin() {
  router.push({ path: '/login', query: { redirect: '/student' } })
}

function goRegister() {
  router.push({ path: '/login', query: { tab: 'register', redirect: '/student' } })
}

onMounted(() => {
  if (auth.isLoggedIn) {
    loadProfile()
  }
})
</script>

<style scoped>
.guest-card {
  min-height: 360px;
}
.guest-tip {
  text-align: center;
  color: #909399;
  font-size: 13px;
  margin-top: -8px;
}
.tip {
  color: #606266;
  font-size: 13px;
  margin-top: 0;
}
.code-box {
  display: flex;
  align-items: center;
  gap: 12px;
}
.code {
  font-size: 26px;
  font-weight: 500;
  letter-spacing: 4px;
  color: #409eff;
}
.tip-inline {
  color: #909399;
  font-size: 12px;
  margin-left: 8px;
}
</style>
