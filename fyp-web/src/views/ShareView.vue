<template>
  <div class="share-page">
    <el-card class="share-card" v-loading="loading">
      <template #header>
        <div class="share-header">
          <div>
            <div class="share-title">{{ plan?.name || '志愿方案（只读分享）' }}</div>
            <div class="share-sub">只读分享 · 数据仅供参考，正式填报请以省考试院公布为准</div>
          </div>
          <el-button @click="onPrint">打印 / 另存为 PDF</el-button>
        </div>
      </template>

      <el-result v-if="error" icon="warning" title="分享内容不可用" :sub-title="error">
        <template #extra>
          <el-button type="primary" @click="goLogin">登录系统</el-button>
        </template>
      </el-result>

      <template v-else-if="plan">
        <el-alert type="info" :closable="false" show-icon class="share-note"
                  :title="plan.note || '该页面为方案只读分享，不含账号与联系方式'" />

        <el-descriptions :column="4" border class="desc">
          <el-descriptions-item label="省份 / 年份">{{ plan.province || '—' }} / {{ plan.examYear || '—' }}</el-descriptions-item>
          <el-descriptions-item label="科类">{{ plan.category || '—' }}</el-descriptions-item>
          <el-descriptions-item label="分数 / 位次">{{ plan.score ?? '—' }} 分 / {{ plan.rankNo ?? '—' }} 位</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="plan.status === 'CONFIRMED' ? 'success' : 'info'">
              {{ plan.status === 'CONFIRMED' ? '已确认' : '草稿' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="志愿数量">{{ plan.itemCount ?? 0 }} 个</el-descriptions-item>
          <el-descriptions-item label="风险等级">
            <el-tag size="small" :type="riskTagType(plan.riskLevel)">{{ plan.riskLevel || '—' }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="平均录取概率">
            {{ ((plan.probabilities?.average ?? 0) * 100).toFixed(1) }}%
          </el-descriptions-item>
          <el-descriptions-item label="至少一个录取（近似）">
            {{ plan.probabilities?.atLeastOneAdmittedPercent ?? 0 }}%
          </el-descriptions-item>
          <el-descriptions-item label="冲 / 稳 / 保" :span="2">
            <el-tag type="danger" effect="plain" size="small">冲 {{ plan.gradient?.chong ?? 0 }}</el-tag>
            <el-tag type="warning" effect="plain" size="small" class="ml">稳 {{ plan.gradient?.wen ?? 0 }}</el-tag>
            <el-tag type="success" effect="plain" size="small" class="ml">保 {{ plan.gradient?.bao ?? 0 }}</el-tag>
            <el-tag type="info" effect="plain" size="small" class="ml">待评估 {{ plan.gradient?.unknown ?? 0 }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="分享时间" :span="2">{{ formatDateTime(plan.sharedAt) }}</el-descriptions-item>
          <el-descriptions-item label="有效期至" :span="2">{{ formatDateTime(plan.expiresAt) }}</el-descriptions-item>
        </el-descriptions>

        <div v-if="plan.gradient?.tips?.length" class="tips">
          <el-alert v-for="(tip, i) in plan.gradient.tips" :key="i" :title="tip" type="warning"
                    :closable="false" show-icon class="tip" />
        </div>

        <el-table :data="plan.items || []" border stripe class="item-table">
          <el-table-column prop="sortOrder" label="序号" width="64" />
          <el-table-column prop="schoolName" label="院校名称" min-width="160" />
          <el-table-column prop="majorName" label="专业名称" min-width="160" />
          <el-table-column prop="batch" label="批次" width="110" />
          <el-table-column prop="subjectRequirement" label="选科要求" min-width="150" />
          <el-table-column label="录取概率" width="210">
            <template #default="{ row }">
              <el-progress v-if="row.probability !== null && row.probability !== undefined"
                           :percentage="Math.round(Number(row.probability) * 1000) / 10"
                           :color="probColor(row.probability)" />
              <span v-else class="muted">待评估</span>
            </template>
          </el-table-column>
          <el-table-column label="分档" width="80">
            <template #default="{ row }">
              <el-tag v-if="row.bucket" size="small" :type="bucketType(row.bucket)">{{ row.bucket }}</el-tag>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
          <el-table-column prop="predictedRank" label="预测门槛位次" width="120" />
        </el-table>
      </template>

      <div class="share-footer">
        <span>高考志愿辅助填报系统 · 分享码 {{ code }}</span>
        <el-button link type="primary" @click="goLogin">登录后创建自己的方案</el-button>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getSharedPlan } from '../api/recommend'
import { formatDateTime } from '../utils/format'

const route = useRoute()
const router = useRouter()
const code = String(route.params.code || '')
const plan = ref(null)
const error = ref('')
const loading = ref(true)

const riskTagType = (level) => {
  if (!level) return 'info'
  if (level.includes('高')) return 'danger'
  if (level.includes('偏') || level.includes('不足')) return 'warning'
  if (level.includes('均衡')) return 'success'
  return 'info'
}
const bucketType = (bucket) => (bucket === '冲' ? 'danger' : bucket === '稳' ? 'warning' : 'success')
const probColor = (p) => (p >= 0.7 ? '#67c23a' : p >= 0.35 ? '#e6a23c' : '#f56c6c')

async function load() {
  loading.value = true
  try {
    plan.value = await getSharedPlan(code)
    document.title = `${plan.value?.name || '志愿方案'} · 只读分享`
  } catch (e) {
    error.value = e?.message ? String(e.message) : '分享码无效或分享已取消'
  } finally {
    loading.value = false
  }
}

function onPrint() {
  window.print()
}

function goLogin() {
  router.push('/login')
}

onMounted(load)
</script>

<style scoped>
.share-page {
  min-height: 100vh;
  background: #f5f7fa;
  padding: 28px;
}
.share-card {
  max-width: 1280px;
  margin: 0 auto;
}
.share-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.share-title {
  font-size: 18px;
  font-weight: 500;
}
.share-sub {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}
.share-note {
  margin-bottom: 12px;
}
.desc {
  margin-bottom: 12px;
}
.tips {
  margin-bottom: 12px;
}
.tip {
  margin-bottom: 6px;
}
.item-table {
  margin-top: 8px;
}
.muted {
  color: #c0c4cc;
}
.ml {
  margin-left: 6px;
}
.share-footer {
  margin-top: 20px;
  display: flex;
  justify-content: space-between;
  color: #909399;
  font-size: 12px;
}
@media print {
  .share-page {
    padding: 0;
    background: #fff;
  }
  .share-header .el-button,
  .share-footer .el-button {
    display: none;
  }
}
</style>
