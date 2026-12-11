<template>
  <div>
    <el-tabs v-model="activeTab">
      <el-tab-pane label="方案评估" name="assessment">
        <el-alert v-if="!auth.isLoggedIn" type="info" :closable="false" show-icon class="guest-tip"
                  title="游客浏览：登录后可查看、评估、分享和导出自己的志愿方案。" />
        <el-card>
          <div class="toolbar no-print">
            <el-select v-model="selectedPlanId" placeholder="选择要评估的方案" style="width: 300px"
                       @change="loadAssessment">
              <el-option v-for="p in plans" :key="p.id"
                         :label="`${p.name}（${p.status === 'CONFIRMED' ? '已确认' : '草稿'}）`" :value="p.id" />
            </el-select>
            <el-button @click="loadAssessment">刷新</el-button>
            <el-button :disabled="toolbarDisabled" @click="onRename">重命名</el-button>
            <el-button :disabled="toolbarDisabled" @click="onDuplicate">复制方案</el-button>
            <el-button type="warning" plain :disabled="toolbarDisabled" @click="openShare">分享方案</el-button>
            <el-button type="primary" plain :disabled="toolbarDisabled" @click="onExportCsv">导出 Excel（CSV）</el-button>
            <el-button type="success" plain :disabled="toolbarDisabled" @click="onExportPdf">导出 PDF</el-button>
            <el-button :disabled="toolbarDisabled" @click="onRecompute">重新评估</el-button>
            <el-button v-if="aiEnabled" type="primary" plain :disabled="toolbarDisabled"
                       :loading="aiAuditing" @click="onAiAudit">AI 体检</el-button>
          </div>

          <el-alert type="info" :closable="false" show-icon class="model-note"
                    title="概率为基于近三年录取数据的模型估计（位次法 + 线差法加权）；回测显示冲/稳/保实际录取率约为 16.6% / 56.7% / 93.6%，仅供参考。数据更新后可点“重新评估”刷新概率（不改变志愿内容）。" />

          <template v-if="assessment">
            <el-descriptions :column="4" border class="desc">
              <el-descriptions-item label="方案名称">{{ assessment.name }}</el-descriptions-item>
              <el-descriptions-item label="状态">
                <el-tag size="small" :type="assessment.status === 'CONFIRMED' ? 'success' : 'info'">
                  {{ assessment.status === 'CONFIRMED' ? '已确认' : '草稿' }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="省份/科类">{{ assessment.province }} / {{ assessment.category }}</el-descriptions-item>
              <el-descriptions-item label="分数/位次">{{ assessment.score ?? '—' }} 分 / {{ assessment.rankNo ?? '—' }} 位</el-descriptions-item>
              <el-descriptions-item label="志愿数量">{{ assessment.itemCount }} 个</el-descriptions-item>
              <el-descriptions-item label="风险等级">
                <el-tag size="small" :type="riskTagType(assessment.riskLevel)">{{ assessment.riskLevel }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="平均录取概率">
                {{ (assessment.probabilities.average * 100).toFixed(1) }}%
              </el-descriptions-item>
              <el-descriptions-item label="至少一个录取（近似）">
                {{ assessment.probabilities.atLeastOneAdmittedPercent }}%
              </el-descriptions-item>
              <el-descriptions-item label="冲 / 稳 / 保" :span="2">
                <el-tag type="danger" effect="plain" size="small">冲 {{ assessment.gradient.chong }}</el-tag>
                <el-tag type="warning" effect="plain" size="small" class="ml">稳 {{ assessment.gradient.wen }}</el-tag>
                <el-tag type="success" effect="plain" size="small" class="ml">保 {{ assessment.gradient.bao }}</el-tag>
                <el-tag type="info" effect="plain" size="small" class="ml">待评估 {{ assessment.gradient.unknown }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="志愿顺序">
                <el-tag size="small" :type="assessment.orderOk ? 'success' : 'warning'">
                  {{ assessment.orderOk ? '符合冲→稳→保梯度' : '未按冲→稳→保排列' }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="说明" :span="2">
                {{ assessment.probabilities.note }}
              </el-descriptions-item>
            </el-descriptions>

            <div v-if="assessment.gradient.tips && assessment.gradient.tips.length" class="tips">
              <el-alert v-for="(tip, i) in assessment.gradient.tips" :key="i" :title="tip"
                        type="warning" :closable="false" show-icon class="tip" />
            </div>

            <div v-if="aiEnabled" class="ai-audit-card">
              <div class="ai-audit-head">
                <div>
                  <span class="ai-badge">✨ AI</span>
                  <b>方案体检</b>
                  <span class="sub">基于当前方案的真实评估数据，只给诊断和建议，不直接修改方案</span>
                </div>
                <el-button size="small" type="primary" plain :loading="aiAuditing" @click="onAiAudit">
                  {{ aiAudit ? '重新体检' : '开始体检' }}
                </el-button>
              </div>
              <el-alert v-if="aiAuditError" type="warning" :closable="false" show-icon :title="aiAuditError" />
              <div v-if="aiAudit" class="ai-audit-body">
                <p class="ai-audit-summary">{{ aiAudit.summary }}</p>
                <div v-for="(finding, i) in aiAudit.findings" :key="i" class="ai-finding">
                  <el-tag size="small" :type="aiLevelType(finding.level)">{{ finding.level }}</el-tag>
                  <b>{{ finding.title }}</b>
                  <div v-if="finding.evidence" class="ai-finding-line">依据：{{ finding.evidence }}</div>
                  <div v-if="finding.advice" class="ai-finding-line">建议：{{ finding.advice }}</div>
                </div>
                <div v-if="aiAudit.nextSteps?.length" class="ai-next-steps">
                  <div class="ai-section-title">下一步</div>
                  <div v-for="(step, i) in aiAudit.nextSteps" :key="i">· {{ step }}</div>
                </div>
                <div class="ai-disclaimer">{{ aiAudit.disclaimer }}</div>
              </div>
            </div>

            <el-table :data="assessment.items" border stripe class="item-table">
              <el-table-column prop="sortOrder" label="序号" width="64" />
              <el-table-column prop="schoolName" label="院校名称" min-width="160" />
              <el-table-column prop="majorName" label="专业名称" min-width="160" />
              <el-table-column prop="batch" label="批次" width="100" />
              <el-table-column label="录取概率" width="220">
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
              <el-table-column prop="subjectRequirement" label="选科要求" min-width="150" />
            </el-table>
          </template>
          <el-empty v-else description="请选择方案后查看评估结果" :image-size="70" />
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="方案对比" name="compare">
        <el-card>
          <div class="compare-select">
            <span class="label">选择 2~6 套方案进行对比：</span>
            <el-checkbox-group v-model="compareIds">
              <el-checkbox v-for="p in plans" :key="p.id" :value="p.id" class="plan-check">
                {{ p.name }}（{{ p.status === 'CONFIRMED' ? '已确认' : '草稿' }}）
              </el-checkbox>
            </el-checkbox-group>
            <el-button type="primary" :disabled="compareIds.length < 2" :loading="comparing" @click="onCompare">
              开始对比
            </el-button>
          </div>
          <el-table v-if="compare" :data="compare.plans" border stripe class="compare-table">
            <el-table-column prop="name" label="方案名称" min-width="150" />
            <el-table-column prop="status" label="状态" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'CONFIRMED' ? 'success' : 'info'">
                  {{ row.status === 'CONFIRMED' ? '已确认' : '草稿' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="score" label="分数" width="80" />
            <el-table-column prop="rankNo" label="位次" width="100" />
            <el-table-column prop="itemCount" label="志愿数" width="80" />
            <el-table-column label="冲/稳/保" width="150">
              <template #default="{ row }">
                {{ row.gradient.chong }} / {{ row.gradient.wen }} / {{ row.gradient.bao }}
              </template>
            </el-table-column>
            <el-table-column label="平均概率" width="110">
              <template #default="{ row }">{{ (row.probabilities.average * 100).toFixed(1) }}%</template>
            </el-table-column>
            <el-table-column label="至少一个录取" width="120">
              <template #default="{ row }">{{ row.probabilities.atLeastOneAdmittedPercent }}%</template>
            </el-table-column>
            <el-table-column label="风险等级" width="110">
              <template #default="{ row }">
                <el-tag size="small" :type="riskTagType(row.riskLevel)">{{ row.riskLevel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="顺序" width="150">
              <template #default="{ row }">
                <el-tag size="small" :type="row.orderOk ? 'success' : 'warning'">
                  {{ row.orderOk ? '符合梯度' : '未按梯度' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-else description="勾选至少两套方案开始对比" :image-size="70" />
        </el-card>
      </el-tab-pane>
      <el-tab-pane v-if="isParent" label="孩子方案（只读）" name="children">
        <el-card>
          <el-alert type="info" :closable="false" show-icon
                    title="家长可只读查看已绑定考生的志愿方案（依据家长绑定关系自动可见，不可修改）。" />
          <div class="compare-select" style="margin-top: 12px" v-if="children.length">
            <span class="label">已绑定考生：</span>
            <el-select v-model="selectedChildId" style="width: 220px" @change="loadChildPlans">
              <el-option v-for="c in children" :key="c.studentUserId"
                         :label="`${c.username}（${c.relation || '家长'}）`" :value="c.studentUserId" />
            </el-select>
          </div>
          <el-empty v-if="children.length === 0" description="尚未绑定考生，请先到「绑定的考生」页面绑定" :image-size="70" />
          <el-table v-else :data="childPlans" border stripe class="compare-table">
            <el-table-column prop="name" label="方案名称" min-width="150" />
            <el-table-column prop="status" label="状态" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 'CONFIRMED' ? 'success' : 'info'">
                  {{ row.status === 'CONFIRMED' ? '已确认' : '草稿' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="score" label="分数" width="80" />
            <el-table-column prop="rankNo" label="位次" width="100" />
            <el-table-column prop="itemCount" label="志愿数" width="80" />
            <el-table-column label="冲/稳/保" width="120">
              <template #default="{ row }">{{ row.chongCount }} / {{ row.wenCount }} / {{ row.baoCount }}</template>
            </el-table-column>
            <el-table-column prop="riskLevel" label="风险等级" width="110" />
            <el-table-column label="更新时间" width="180">
              <template #default="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="250" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="viewChildPlan(row)">查看评估</el-button>
                <el-button link type="success" @click="exportChildPlanCsv(row)">导出 CSV</el-button>
                <el-button link type="warning" @click="exportChildPlanPdf(row)">导出 PDF</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="childDialogVisible" title="孩子方案评估（只读）" width="82%">
      <template v-if="childAssessment">
        <el-descriptions :column="4" border class="desc">
          <el-descriptions-item label="方案名称">{{ childAssessment.name }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="childAssessment.status === 'CONFIRMED' ? 'success' : 'info'">
              {{ childAssessment.status === 'CONFIRMED' ? '已确认' : '草稿' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="省份/科类">{{ childAssessment.province }} / {{ childAssessment.category }}</el-descriptions-item>
          <el-descriptions-item label="分数/位次">{{ childAssessment.score ?? '—' }} 分 / {{ childAssessment.rankNo ?? '—' }} 位</el-descriptions-item>
          <el-descriptions-item label="志愿数量">{{ childAssessment.itemCount }} 个</el-descriptions-item>
          <el-descriptions-item label="风险等级">
            <el-tag size="small" :type="riskTagType(childAssessment.riskLevel)">{{ childAssessment.riskLevel }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="平均录取概率">
            {{ (childAssessment.probabilities.average * 100).toFixed(1) }}%
          </el-descriptions-item>
          <el-descriptions-item label="至少一个录取（近似）">
            {{ childAssessment.probabilities.atLeastOneAdmittedPercent }}%
          </el-descriptions-item>
          <el-descriptions-item label="冲 / 稳 / 保" :span="2">
            <el-tag type="danger" effect="plain" size="small">冲 {{ childAssessment.gradient.chong }}</el-tag>
            <el-tag type="warning" effect="plain" size="small" class="ml">稳 {{ childAssessment.gradient.wen }}</el-tag>
            <el-tag type="success" effect="plain" size="small" class="ml">保 {{ childAssessment.gradient.bao }}</el-tag>
            <el-tag type="info" effect="plain" size="small" class="ml">待评估 {{ childAssessment.gradient.unknown }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="志愿顺序">
            <el-tag size="small" :type="childAssessment.orderOk ? 'success' : 'warning'">
              {{ childAssessment.orderOk ? '符合冲→稳→保梯度' : '未按冲→稳→保排列' }}
            </el-tag>
          </el-descriptions-item>
        </el-descriptions>
        <div v-if="childAssessment.gradient.tips && childAssessment.gradient.tips.length" class="tips">
          <el-alert v-for="(tip, i) in childAssessment.gradient.tips" :key="i" :title="tip"
                    type="warning" :closable="false" show-icon class="tip" />
        </div>
        <el-table :data="childAssessment.items" border stripe>
          <el-table-column prop="sortOrder" label="序号" width="64" />
          <el-table-column prop="schoolName" label="院校名称" min-width="160" />
          <el-table-column prop="majorName" label="专业名称" min-width="160" />
          <el-table-column prop="batch" label="批次" width="100" />
          <el-table-column label="录取概率" width="220">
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
      <el-empty v-else description="加载中..." :image-size="60" />
      <template #footer>
        <el-button @click="childDialogVisible = false">关闭</el-button>
        <el-button type="primary" plain @click="exportChildFromDialog">导出 CSV</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="shareDialogVisible" title="方案只读分享" width="560px">
      <el-alert type="info" :closable="false" show-icon
                title="分享码只包含方案信息、志愿项与概率，不包含账号和联系方式；分享码有效期为 30 天，过期后需要重新生成。" />
      <div v-if="shareInfo?.shareCode && !shareInfo?.expired" class="share-box">
        <el-form label-width="90px">
          <el-form-item label="分享码">
            <el-input :model-value="shareInfo.shareCode" readonly style="width: 220px" />
            <el-button type="primary" plain @click="copyText(shareInfo.shareCode)">复制分享码</el-button>
          </el-form-item>
          <el-form-item label="分享链接">
            <el-input :model-value="shareLink" readonly />
          </el-form-item>
          <el-form-item label="生成时间">
            <span>{{ formatDateTime(shareInfo.sharedAt) }}</span>
          </el-form-item>
          <el-form-item label="有效期至">
            <span>{{ formatDateTime(shareInfo.expiresAt) }}</span>
          </el-form-item>
        </el-form>
        <div class="share-actions">
          <el-button type="primary" @click="copyText(shareLink)">复制分享链接</el-button>
          <el-button @click="openSharedPage">打开分享页</el-button>
          <el-button type="danger" plain @click="onRevokeShare">取消分享</el-button>
        </div>
      </div>
      <el-empty v-else :description="shareInfo?.expired ? '分享已过期，请重新生成分享码' : '尚未分享该方案'" :image-size="70">
        <el-button type="primary" @click="onGenerateShare">{{ shareInfo?.expired ? '重新生成分享码' : '生成分享码' }}</el-button>
      </el-empty>
      <template #footer>
        <el-button @click="shareDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import { useLoginGate } from '../composables/useLoginGate'
import {
  comparePlans, createPlanShare, duplicatePlan, exportPlanCsv, exportPlanPdf as exportPlanPdfApi,
  exportStudentPlanCsv, exportStudentPlanPdf, getPlanAssessment,
  getPlanShare, getStudentPlanAssessment, listChildren, listPlans, listStudentPlans, recomputePlan,
  revokePlanShare, updatePlan, auditPlan, getAiStatus
} from '../api/recommend'
import { formatDateTime } from '../utils/format'

const auth = useAuthStore()
const { ensureLogin } = useLoginGate()
const isParent = computed(() => auth.role === 'PARENT')

const activeTab = ref('assessment')
const plans = ref([])
const selectedPlanId = ref(null)
const assessment = ref(null)
const toolbarDisabled = computed(() => auth.isLoggedIn && !selectedPlanId.value)
const aiEnabled = ref(false)
const aiAuditing = ref(false)
const aiAudit = ref(null)
const aiAuditError = ref('')
const compareIds = ref([])
const compare = ref(null)
const comparing = ref(false)

// 家长只读查看孩子方案
const children = ref([])
const selectedChildId = ref(null)
const childPlans = ref([])
const childDialogVisible = ref(false)
const childAssessment = ref(null)

const shareDialogVisible = ref(false)
const shareInfo = ref(null)
const shareLink = computed(() => {
  const code = shareInfo.value?.shareCode
  return code && !shareInfo.value?.expired ? `${window.location.origin}/share/${code}` : ''
})

const riskTagType = (level) => {
  if (!level) return 'info'
  if (level.includes('高')) return 'danger'
  if (level.includes('偏') || level.includes('不足')) return 'warning'
  if (level.includes('均衡')) return 'success'
  return 'info'
}
const bucketType = (bucket) => (bucket === '冲' ? 'danger' : bucket === '稳' ? 'warning' : 'success')
const probColor = (p) => (p >= 0.7 ? '#67c23a' : p >= 0.35 ? '#e6a23c' : '#f56c6c')
const aiLevelType = (level) => (level === '高' ? 'danger' : level === '中' ? 'warning' : 'success')

async function loadAiStatus() {
  try {
    const data = await getAiStatus()
    aiEnabled.value = data?.enabled === true
  } catch (e) {
    aiEnabled.value = false
  }
}

async function onAiAudit() {
  if (!(await ensureLogin('登录后才能使用 AI 方案体检'))) {
    return
  }
  if (!selectedPlanId.value) {
    return
  }
  aiAuditing.value = true
  aiAuditError.value = ''
  try {
    aiAudit.value = await auditPlan(selectedPlanId.value)
  } catch (e) {
    aiAuditError.value = e?.message ? String(e.message) : 'AI 方案体检失败，请稍后重试'
  } finally {
    aiAuditing.value = false
  }
}

async function loadPlans() {
  if (!auth.isLoggedIn) {
    plans.value = []
    return
  }
  plans.value = await listPlans()
  if (!selectedPlanId.value && plans.value.length) {
    selectedPlanId.value = plans.value[0].id
  }
}

async function loadAssessment() {
  if (!auth.isLoggedIn) {
    await ensureLogin('登录后才能查看方案评估')
    return
  }
  if (!selectedPlanId.value) return
  aiAudit.value = null
  aiAuditError.value = ''
  assessment.value = await getPlanAssessment(selectedPlanId.value)
}

async function onRecompute() {
  if (!(await ensureLogin('登录后才能重新评估方案'))) {
    return
  }
  await recomputePlan(selectedPlanId.value)
  await loadAssessment()
  ElMessage.success('已重新评估（仅更新概率，不改变志愿内容）')
}

async function onRename() {
  if (!(await ensureLogin('登录后才能重命名方案'))) {
    return
  }
  const current = assessment.value?.name || plans.value.find((p) => p.id === selectedPlanId.value)?.name || ''
  try {
    const { value } = await ElMessageBox.prompt('请输入新的方案名称', '重命名方案', {
      inputValue: current,
      inputPattern: /\S+/,
      inputErrorMessage: '方案名称不能为空'
    })
    await updatePlan(selectedPlanId.value, { name: value.trim() })
    await loadPlans()
    await loadAssessment()
    ElMessage.success('方案已重命名')
  } catch (e) {
    // 用户取消
  }
}

async function onDuplicate() {
  if (!(await ensureLogin('登录后才能复制方案'))) {
    return
  }
  const data = await duplicatePlan(selectedPlanId.value)
  await loadPlans()
  selectedPlanId.value = data.id
  await loadAssessment()
  ElMessage.success('已复制方案（包含全部志愿项）')
}

async function openShare() {
  if (!(await ensureLogin('登录后才能分享方案'))) {
    return
  }
  shareInfo.value = await getPlanShare(selectedPlanId.value)
  shareDialogVisible.value = true
}

async function onGenerateShare() {
  shareInfo.value = await createPlanShare(selectedPlanId.value)
  ElMessage.success('分享码已生成')
}

async function onRevokeShare() {
  try {
    await ElMessageBox.confirm('取消分享后旧分享码立即失效，确定取消吗？', '取消分享', { type: 'warning' })
  } catch (e) {
    return
  }
  await revokePlanShare(selectedPlanId.value)
  shareInfo.value = await getPlanShare(selectedPlanId.value)
  ElMessage.success('已取消分享')
}

function openSharedPage() {
  if (shareLink.value) {
    window.open(shareLink.value, '_blank')
  }
}

async function copyText(text) {
  if (!text) {
    return
  }
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制')
  } catch (e) {
    ElMessage.warning('复制失败，请手动选择复制')
  }
}

async function onExportCsv() {
  if (!(await ensureLogin('登录后才能导出方案'))) {
    return
  }
  const blob = await exportPlanCsv(selectedPlanId.value)
  const file = new Blob([blob], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = `志愿方案-${assessment.value?.name || selectedPlanId.value}.csv`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
  ElMessage.success('已导出 CSV，可用 Excel 打开')
}

async function onExportPdf() {
  if (!(await ensureLogin('登录后才能导出方案 PDF'))) {
    return
  }
  if (!selectedPlanId.value) {
    return
  }
  const blob = await exportPlanPdfApi(selectedPlanId.value)
  const file = new Blob([blob], { type: 'application/pdf' })
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = `志愿方案-${assessment.value?.name || selectedPlanId.value}.pdf`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
  ElMessage.success('PDF 已导出')
}

function onPrintPdf() {
  ElMessage.info('在打印对话框中选择“另存为 PDF”即可导出 PDF')
  window.print()
}

async function onCompare() {
  if (!(await ensureLogin('登录后才能对比方案'))) {
    return
  }
  comparing.value = true
  try {
    compare.value = await comparePlans(compareIds.value)
  } finally {
    comparing.value = false
  }
}

/* ===== 家长只读查看孩子方案 ===== */
async function loadChildren() {
  if (!isParent.value) return
  children.value = await listChildren()
  if (children.value.length) {
    selectedChildId.value = children.value[0].studentUserId
    await loadChildPlans()
  }
}

async function loadChildPlans() {
  if (!selectedChildId.value) return
  childPlans.value = await listStudentPlans(selectedChildId.value)
}

async function viewChildPlan(row) {
  childAssessment.value = await getStudentPlanAssessment(selectedChildId.value, row.id)
  childDialogVisible.value = true
}

function downloadBlob(blob, filename, mime = 'text/csv;charset=utf-8') {
  const file = new Blob([blob], { type: mime })
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

async function exportChildPlanCsv(row) {
  const blob = await exportStudentPlanCsv(selectedChildId.value, row.id)
  downloadBlob(blob, `孩子志愿方案-${row.name || row.id}.csv`)
  ElMessage.success('已导出 CSV，可用 Excel 打开')
}

async function exportChildPlanPdf(row) {
  const blob = await exportStudentPlanPdf(selectedChildId.value, row.id)
  downloadBlob(blob, `孩子志愿方案-${row.name || row.id}.pdf`, 'application/pdf')
  ElMessage.success('已导出 PDF')
}

async function exportChildFromDialog() {
  if (!childAssessment.value) return
  const blob = await exportStudentPlanCsv(selectedChildId.value, childAssessment.value.planId)
  downloadBlob(blob, `孩子志愿方案-${childAssessment.value.name || childAssessment.value.planId}.csv`)
  ElMessage.success('已导出 CSV，可用 Excel 打开')
}

onMounted(async () => {
  await loadAiStatus()
  if (!auth.isLoggedIn) {
    return
  }
  await loadPlans()
  if (isParent.value) {
    activeTab.value = 'children'
    await loadChildren()
  }
  await loadAssessment()
})
</script>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}
.guest-tip {
  margin-bottom: 12px;
}
.desc {
  margin-bottom: 12px;
}
.ml {
  margin-left: 6px;
}
.tips {
  margin-bottom: 12px;
}
.tip {
  margin-bottom: 6px;
}
.muted {
  color: #c0c4cc;
}
.item-table {
  margin-top: 8px;
}
.compare-select {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}
.compare-select .label {
  color: #606266;
  font-size: 13px;
}
.plan-check {
  margin-right: 10px;
}
.compare-table {
  margin-top: 8px;
}
.share-box {
  margin-top: 16px;
}
.share-actions {
  display: flex;
  gap: 10px;
  justify-content: flex-end;
}
.model-note {
  margin-top: 10px;
}
.ai-audit-card {
  border: 1px solid #e1eaf7;
  border-radius: 8px;
  padding: 12px 14px;
  margin: 12px 0;
  background: #fafcff;
}
.ai-audit-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  color: #303133;
}
.ai-badge {
  display: inline-block;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 4px;
  padding: 1px 5px;
  margin-right: 4px;
  font-size: 12px;
}
.ai-audit-body {
  margin-top: 10px;
  color: #606266;
  font-size: 13px;
  line-height: 1.8;
}
.ai-audit-summary {
  color: #303133;
  font-size: 14px;
  margin: 4px 0 8px;
}
.ai-finding {
  padding: 8px 0;
  border-top: 1px dashed #e1eaf7;
}
.ai-finding b {
  margin-left: 6px;
}
.ai-finding-line {
  margin-top: 3px;
}
.ai-next-steps {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed #e1eaf7;
}
.ai-section-title {
  font-weight: 600;
  color: #303133;
  margin-bottom: 3px;
}
.ai-disclaimer {
  margin-top: 8px;
  color: #a8abb2;
  font-size: 12px;
}
</style>
