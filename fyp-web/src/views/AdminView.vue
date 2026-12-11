<template>
  <div>
    <el-tabs v-model="activeTab">
      <el-tab-pane label="数据总览" name="overview">
        <el-row :gutter="16" class="stat-row">
          <el-col :span="4"><el-card shadow="hover"><div class="stat-num">{{ formatNum(stats.coverage?.schools) }}</div><div class="stat-label">院校数</div></el-card></el-col>
          <el-col :span="4"><el-card shadow="hover"><div class="stat-num">{{ formatNum(stats.tables?.university) }}</div><div class="stat-label">院校档案</div></el-card></el-col>
          <el-col :span="4"><el-card shadow="hover"><div class="stat-num">{{ formatNum(stats.tables?.enrollment_plan) }}</div><div class="stat-label">招生计划（已去重）</div></el-card></el-col>
          <el-col :span="4"><el-card shadow="hover"><div class="stat-num">{{ formatNum(stats.tables?.major_admission_score) }}</div><div class="stat-label">专业录取记录</div></el-card></el-col>
          <el-col :span="4"><el-card shadow="hover"><div class="stat-num">{{ formatNum(stats.tables?.score_ranking) }}</div><div class="stat-label">一分一段记录</div></el-card></el-col>
          <el-col :span="4"><el-card shadow="hover"><div class="stat-num">{{ formatNum(stats.tables?.sys_user) }}</div><div class="stat-label">注册用户</div></el-card></el-col>
        </el-row>

        <el-card class="chart-card">
          <template #header>
            <div class="card-header">
              <span>录取趋势可视化（ECharts）</span>
              <div class="toolbar">
                <el-select v-model="trendQuery.province" style="width: 110px" @change="onProvinceChange">
                  <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
                </el-select>
                <el-select v-model="trendQuery.category" style="width: 110px" @change="onCategoryChange">
                  <el-option v-for="c in categoryOptions" :key="c" :label="c" :value="c" />
                </el-select>
                <el-button size="small" @click="loadTrend">刷新</el-button>
              </div>
            </div>
          </template>
          <el-alert v-if="trend.historyMappingNote" type="warning" :closable="false" show-icon
                    :title="trend.historyMappingNote" class="mapping-note" />
          <div ref="chartRef" class="chart"></div>
          <el-alert type="info" :closable="false" show-icon
                    title="招生计划数（柱状，右轴）与平均录取分/本科批次控制线（折线，左轴）随年份变化。" />
        </el-card>

        <el-card class="chart-card">
          <template #header>
            <span>热门院校 TOP10（{{ trendQuery.province }} · {{ trendQuery.category }} · {{ trend.latestYear || '—' }} 年招生计划数）</span>
          </template>
          <el-table :data="trend.topSchools || []" size="small" border>
            <el-table-column type="index" label="排名" width="70" />
            <el-table-column prop="schoolName" label="院校名称" min-width="220" />
            <el-table-column prop="planTotal" label="招生计划数" width="140" />
          </el-table>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="用户管理" name="users">
        <el-card>
          <div class="toolbar">
            <el-input v-model="userQuery.keyword" placeholder="用户名/手机号/邮箱" clearable
                      style="width: 220px" @keyup.enter="loadUsers" />
            <el-select v-model="userQuery.role" clearable placeholder="角色" style="width: 120px">
              <el-option label="考生" value="STUDENT" />
              <el-option label="家长" value="PARENT" />
              <el-option label="管理员" value="ADMIN" />
            </el-select>
            <el-button type="primary" @click="loadUsers">查询</el-button>
            <el-button @click="onResetUserQuery">重置</el-button>
            <span class="user-stats" v-if="userStats">
              共 {{ userStats.total }} 位用户（考生 {{ userStats.students }} / 家长 {{ userStats.parents }} /
              管理员 {{ userStats.admins }}，禁用 {{ userStats.disabled }}）
            </span>
          </div>
          <el-table :data="users" v-loading="userLoading" border stripe>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="username" label="用户名" min-width="130" />
            <el-table-column prop="role" label="角色" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="row.role === 'ADMIN' ? 'warning' : row.role === 'PARENT' ? 'success' : 'primary'">
                  {{ roleLabel(row.role) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="phone" label="手机号" width="140" />
            <el-table-column prop="email" label="邮箱" min-width="160" />
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-switch :model-value="row.status === 1" @change="(v) => onToggleUser(row, v)" />
              </template>
            </el-table-column>
            <el-table-column prop="lastLoginTime" label="最后登录" width="180" />
            <el-table-column prop="createdAt" label="注册时间" width="180" />
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button link type="warning" @click="onResetPassword(row)">重置密码</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="pager">
            <el-pagination v-model:current-page="userQuery.page" v-model:page-size="userQuery.size"
                           :total="userTotal" :page-sizes="[10, 20, 50]" layout="total, sizes, prev, pager, next"
                           @current-change="loadUsers" @size-change="onUserSizeChange" />
          </div>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="参数配置" name="config">
        <el-card>
          <div class="toolbar">
            <el-button type="primary" :loading="savingConfig" @click="onSaveConfigs">保存全部配置</el-button>
            <el-button @click="loadConfigs">刷新</el-button>
            <span class="user-stats">概率模型权重、冲稳保阈值、推荐数量等系统参数。</span>
          </div>
          <el-table :data="configs" border>
            <el-table-column prop="configKey" label="配置项" width="260" />
            <el-table-column label="配置值" min-width="220">
              <template #default="{ row }">
                <el-input v-model="row.configValue" size="small" />
              </template>
            </el-table-column>
            <el-table-column prop="description" label="说明" min-width="240" />
            <el-table-column prop="updatedAt" label="更新时间" width="180" />
          </el-table>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="数据导入" name="import">
        <el-card>
          <el-row :gutter="16" class="stat-row">
            <el-col :span="8"><el-card shadow="hover"><div class="stat-num">{{ formatNum(importStatus.enrollmentPlan) }}</div><div class="stat-label">招生计划（去重后）</div></el-card></el-col>
            <el-col :span="8"><el-card shadow="hover"><div class="stat-num">{{ formatNum(importStatus.majorScore) }}</div><div class="stat-label">专业录取记录</div></el-card></el-col>
            <el-col :span="8"><el-card shadow="hover"><div class="stat-num">{{ formatNum(importStatus.scoreRanking) }}</div><div class="stat-label">一分一段记录</div></el-card></el-col>
          </el-row>
          <el-alert type="success" :closable="false" show-icon
                    :title="`招生计划数据已去重：${formatNum(importStatus.enrollmentPlan)} 行（原始约 657 万行，去重率 50%）；聚合表刷新时间：${importStatus.majorStatsUpdatedAt || '—'}`" />
          <div class="import-actions">
            <el-button type="primary" :loading="refreshing" @click="onRefreshMajorStats">重建专业聚合表（major_stats）</el-button>
            <el-button @click="loadImportStatus">刷新状态</el-button>
          </div>
          <el-alert type="info" :closable="false" show-icon
                    title="数据导入流程：scripts/import_data.py（arrow→MySQL，招生计划导入时自动去重）→ scripts/refresh_major_stats.py（重建聚合表）。本页“重建专业聚合表”等价于后者。" />
          <p class="note">{{ importStatus.note }}</p>
        </el-card>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as echarts from 'echarts'
import {
  getConfigs, getDataStats, getImportStatus, getTrend, getTrendOptions, getUserStats, listUsers,
  refreshMajorStats, resetUserPassword, updateConfigs, updateUserStatus
} from '../api/admin'

const provinces = ['北京', '天津', '河北', '山西', '内蒙古', '辽宁', '吉林', '黑龙江', '上海', '江苏', '浙江',
  '安徽', '福建', '江西', '山东', '河南', '湖北', '湖南', '广东', '广西', '海南', '重庆', '四川', '贵州',
  '云南', '西藏', '陕西', '甘肃', '青海', '宁夏', '新疆']
const categoryOptions = ref(['物理类', '历史类', '理科', '文科', '综合'])

const activeTab = ref('overview')
const chartRef = ref(null)
let chart = null

const stats = ref({ tables: {}, coverage: {} })
const trendQuery = reactive({ province: '广东', category: '物理类' })
const trend = ref({ years: [], topSchools: [] })
const trendLoading = ref(false)

const userStats = ref(null)
const users = ref([])
const userTotal = ref(0)
const userLoading = ref(false)
const userQuery = reactive({ keyword: '', role: '', page: 1, size: 10 })

const configs = ref([])
const savingConfig = ref(false)

const importStatus = ref({})
const refreshing = ref(false)

function formatNum(v) {
  if (v === null || v === undefined) return '—'
  return Number(v).toLocaleString('zh-CN')
}

function roleLabel(role) {
  return { STUDENT: '考生', PARENT: '家长', ADMIN: '管理员' }[role] || role
}

async function loadStats() {
  stats.value = await getDataStats()
}

async function loadTrend() {
  trendLoading.value = true
  try {
    trend.value = await getTrend({ province: trendQuery.province, category: trendQuery.category })
    await nextTick()
    renderChart()
  } finally {
    trendLoading.value = false
  }
}

/** 按省份加载实际存在的科类，避免选到该省没有数据的组合。 */
async function loadTrendOptions() {
  const data = await getTrendOptions({ province: trendQuery.province })
  const list = (data.categories || []).map((c) => c.value)
  if (list.length) {
    categoryOptions.value = list
  }
  if (!categoryOptions.value.includes(trendQuery.category)) {
    trendQuery.category = categoryOptions.value[0] || ''
  }
}

async function onProvinceChange() {
  await loadTrendOptions()
  await loadTrend()
}

async function onCategoryChange() {
  await loadTrend()
}

function renderChart() {
  if (!chartRef.value) return
  if (!chart) {
    chart = echarts.init(chartRef.value)
  }
  const years = (trend.value.years || []).map((y) => y.examYear + '年')
  const planTotals = (trend.value.years || []).map((y) => Number(y.planTotal || 0))
  const avgScores = (trend.value.years || []).map((y) => (y.avgScore == null ? null : Number(y.avgScore)))
  const controlLines = (trend.value.years || []).map((y) => (y.controlLine == null ? null : Number(y.controlLine)))
  chart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['招生计划数', '平均录取分', '本科批次控制线'] },
    grid: { left: 60, right: 80, top: 50, bottom: 40 },
    xAxis: { type: 'category', data: years },
    yAxis: [
      { type: 'value', name: '分数', min: 0, max: 750 },
      { type: 'value', name: '招生计划数', splitLine: { show: false } }
    ],
    series: [
      {
        name: '招生计划数', type: 'bar', yAxisIndex: 1, data: planTotals,
        itemStyle: { color: '#409eff', opacity: 0.65 }, barMaxWidth: 46
      },
      {
        name: '平均录取分', type: 'line', yAxisIndex: 0, smooth: true, data: avgScores,
        itemStyle: { color: '#e6a23c' }, symbolSize: 8
      },
      {
        name: '本科批次控制线', type: 'line', yAxisIndex: 0, smooth: true, data: controlLines,
        itemStyle: { color: '#f56c6c' }, symbolSize: 8, lineStyle: { type: 'dashed' }
      }
    ]
  })
  chart.resize()
}

async function loadUsers() {
  userLoading.value = true
  try {
    const data = await listUsers(userQuery)
    users.value = data.records || []
    userTotal.value = data.total || 0
  } finally {
    userLoading.value = false
  }
}

async function loadUserStats() {
  userStats.value = await getUserStats()
}

function onResetUserQuery() {
  userQuery.keyword = ''
  userQuery.role = ''
  userQuery.page = 1
  loadUsers()
}

function onUserSizeChange() {
  userQuery.page = 1
  loadUsers()
}

async function onToggleUser(row, enabled) {
  try {
    await updateUserStatus(row.id, enabled ? 1 : 0)
    ElMessage.success(enabled ? '已启用' : '已禁用')
    await loadUsers()
    await loadUserStats()
  } catch (e) {
    await loadUsers()
  }
}

async function onResetPassword(row) {
  try {
    await ElMessageBox.confirm(`确定重置用户「${row.username}」的密码吗？重置后会生成一次性临时密码。`, '重置密码', { type: 'warning' })
  } catch (e) {
    return
  }
  const data = await resetUserPassword(row.id)
  await ElMessageBox.alert(`用户 ${data.username} 的临时密码：${data.temporaryPassword}\n请提示用户登录后尽快修改。`, '密码已重置', {
    type: 'success'
  }).catch(() => {})
  ElMessage.success('密码已重置')
}

async function loadConfigs() {
  configs.value = await getConfigs()
}

async function onSaveConfigs() {
  savingConfig.value = true
  try {
    await updateConfigs(configs.value.map((c) => ({ configKey: c.configKey, configValue: c.configValue })))
    ElMessage.success('配置已保存')
    await loadConfigs()
  } finally {
    savingConfig.value = false
  }
}

async function loadImportStatus() {
  importStatus.value = await getImportStatus()
}

async function onRefreshMajorStats() {
  refreshing.value = true
  try {
    const data = await refreshMajorStats()
    ElMessage.success(`聚合表已重建：${data.rows} 个专业，耗时 ${data.elapsedMs} ms`)
    await loadImportStatus()
  } finally {
    refreshing.value = false
  }
}

function onResize() {
  if (chart) chart.resize()
}

onMounted(async () => {
  // 各模块并行加载，避免串行等待拖慢后台首屏
  await Promise.all([
    loadStats(),
    loadUserStats(),
    loadUsers(),
    loadConfigs(),
    loadImportStatus(),
    (async () => {
      await loadTrendOptions()
      await loadTrend()
    })()
  ])
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  if (chart) {
    chart.dispose()
    chart = null
  }
})
</script>

<style scoped>
.stat-row {
  margin-bottom: 16px;
}
.stat-num {
  font-size: 22px;
  font-weight: 700;
  color: #409eff;
}
.stat-label {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}
.chart-card {
  margin-bottom: 16px;
}
.chart {
  width: 100%;
  height: 360px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.user-stats {
  color: #909399;
  font-size: 12px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
.import-actions {
  margin: 16px 0;
  display: flex;
  gap: 8px;
}
.note {
  color: #909399;
  font-size: 12px;
}
</style>
