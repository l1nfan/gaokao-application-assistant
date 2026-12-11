<template>
  <div>
    <el-alert v-if="!auth.isLoggedIn" type="info" :closable="false" show-icon class="guest-tip">
      <template #title>
        游客浏览：可以查看志愿填报页面，创建/保存方案、添加志愿、确认提交需要登录或注册。
      </template>
    </el-alert>
    <el-alert v-if="isParent" type="info" :closable="false" show-icon class="parent-tip">
      <template #title>
        家长账号：可新建并保存自己的方案草稿；如需查看孩子的志愿方案，请到
        <router-link to="/plans" class="parent-link">方案评估 → 孩子方案</router-link>
        （只读）。
      </template>
    </el-alert>
    <el-row :gutter="16">
      <el-col :span="8">
        <el-card class="plan-card">
          <template #header>
            <div class="card-header">
              <span>我的志愿方案</span>
              <el-button size="small" type="primary" @click="onNewPlan">新建方案</el-button>
            </div>
          </template>
          <el-empty v-if="plans.length === 0" description="还没有方案，填写右侧信息后点保存即可创建" :image-size="60" />
          <div v-else class="plan-list">
            <div v-for="p in plans" :key="p.id" class="plan-item"
                 :class="{ active: p.id === currentPlanId }" @click="selectPlan(p.id)">
              <div class="plan-title">
                <span>{{ p.name }}</span>
                <el-tag size="small" :type="p.status === 'CONFIRMED' ? 'success' : 'info'">
                  {{ p.status === 'CONFIRMED' ? '已确认' : '草稿' }}
                </el-tag>
              </div>
              <div class="plan-meta">{{ p.province }} · {{ p.examYear }} · {{ p.category }} · {{ p.score ?? '—' }} 分</div>
              <div class="plan-meta">
                志愿 {{ p.itemCount }} 个 · 冲 {{ p.chongCount }} / 稳 {{ p.wenCount }} / 保 {{ p.baoCount }}
                <span class="risk">{{ p.riskLevel }}</span>
              </div>
            </div>
          </div>
        </el-card>

        <el-card class="form-card">
          <template #header>
            <span>{{ currentPlanId ? (isConfirmed ? '方案信息（已确认，只读）' : '编辑方案信息') : '新建方案' }}</span>
          </template>
          <el-form :model="planForm" label-width="80px" size="small">
            <el-form-item label="方案名称">
              <el-input v-model="planForm.name" placeholder="如：冲稳保均衡版" :disabled="isConfirmed" />
            </el-form-item>
            <el-form-item label="高考省份">
              <el-select v-model="planForm.province" style="width: 100%" :disabled="isConfirmed">
                <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
              </el-select>
            </el-form-item>
            <el-form-item label="高考年份">
              <el-input-number v-model="planForm.examYear" :min="2022" :max="2030" :disabled="isConfirmed" />
            </el-form-item>
            <el-form-item label="科类">
              <el-select v-model="planForm.category" style="width: 100%" :disabled="isConfirmed">
                <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
              </el-select>
            </el-form-item>
            <el-form-item label="分数">
              <el-input-number v-model="planForm.score" :min="0" :max="750" :disabled="isConfirmed"
                               style="width: 100%" @change="onPlanScoreChange" />
            </el-form-item>
            <el-form-item label="位次">
              <el-input-number v-model="planForm.rankNo" :min="1" :disabled="isConfirmed"
                               style="width: 100%" @change="onPlanRankChange" />
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="planForm.remark" :disabled="isConfirmed" />
            </el-form-item>
          </el-form>
          <div class="form-actions">
            <el-button type="primary" :loading="saving" :disabled="isConfirmed" @click="savePlan">
              {{ currentPlanId ? '保存修改' : '创建方案' }}
            </el-button>
            <el-button v-if="isStudent" type="success" :disabled="!canSubmit" @click="submitCurrentPlan">确认提交</el-button>
            <el-button v-if="currentPlanId && !isConfirmed" type="danger" plain @click="removePlan">删除方案</el-button>
          </div>
          <el-alert v-if="isConfirmed" type="success" :closable="false" show-icon
                    title="方案已确认提交，内容只读；可继续查看评估结果。" />
          <el-alert v-else-if="auth.isLoggedIn && !isStudent" type="info" :closable="false" show-icon
                    title="家长可保存方案草稿，正式提交需由考生本人完成。" />
        </el-card>
      </el-col>

      <el-col :span="16">
        <el-card class="volunteer-card">
          <template #header>
            <div class="card-header">
              <span>志愿表（可拖拽排序）</span>
              <div>
                <el-button size="small" type="primary" :disabled="!planEditable && auth.isLoggedIn" @click="openItemDialog()">添加志愿</el-button>
                <el-button size="small" :disabled="!currentPlanId" @click="recompute">重新评估</el-button>
              </div>
            </div>
          </template>

          <template v-if="currentPlanId">
            <div class="gradient-bar">
              <el-tag type="danger" effect="plain">冲 {{ gradient.chong }}</el-tag>
              <el-tag type="warning" effect="plain">稳 {{ gradient.wen }}</el-tag>
              <el-tag type="success" effect="plain">保 {{ gradient.bao }}</el-tag>
              <el-tag type="info" effect="plain">待评估 {{ gradient.unknown }}</el-tag>
              <span class="risk-label">风险等级：<b>{{ gradient.riskLevel }}</b></span>
            </div>

            <ul v-if="items.length" class="volunteer-list">
              <li v-for="(item, index) in items" :key="item.id"
                  class="volunteer-item" :class="{ dragging: dragIndex === index }"
                  draggable="true" @dragstart="onDragStart(index)" @dragover.prevent @drop="onDrop(index)">
                <span class="drag-handle" title="按住拖拽排序">⋮⋮</span>
                <span class="order" :class="bucketClass(item.bucket)">{{ index + 1 }}</span>
                <div class="vol-info">
                  <div class="vol-school">{{ item.schoolName }} <span class="group">{{ item.majorGroup }}</span></div>
                  <div class="vol-major">{{ item.majorName || '（未指定专业）' }} · {{ item.batch || '—' }} · {{ item.subjectRequirement || '—' }}</div>
                </div>
                <div class="vol-eval">
                  <el-tag v-if="item.bucket" :type="bucketType(item.bucket)" size="small">{{ item.bucket }}</el-tag>
                  <span v-if="item.probability !== null && item.probability !== undefined" class="prob">
                    {{ (Number(item.probability) * 100).toFixed(1) }}%
                  </span>
                  <span v-else class="prob muted">待评估</span>
                  <div class="predicted">预测门槛 {{ item.predictedRank ? item.predictedRank + ' 位' : '—' }}</div>
                </div>
                <div v-if="planEditable" class="ops">
                  <el-button link size="small" :disabled="index === 0" @click="move(index, -1)">上移</el-button>
                  <el-button link size="small" :disabled="index === items.length - 1" @click="move(index, 1)">下移</el-button>
                  <el-button link size="small" type="primary" @click="openItemDialog(item)">编辑</el-button>
                  <el-button link size="small" type="danger" @click="removeItem(item)">删除</el-button>
                </div>
              </li>
            </ul>
            <el-empty v-else description="还没有志愿，点击右上角「添加志愿」" :image-size="60" />

            <div v-if="gradient.tips && gradient.tips.length" class="tips">
              <el-alert v-for="(tip, i) in gradient.tips" :key="i" :title="tip" type="warning"
                        :closable="false" show-icon class="tip" />
            </div>
          </template>
          <el-empty v-else description="请先创建或选择一个方案" :image-size="60" />
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="dialogVisible" :title="editingItemId ? '编辑志愿' : '添加志愿'" width="560px">
      <el-form :model="itemForm" label-width="88px">
        <el-form-item label="院校名称" required>
          <el-select v-model="itemForm.schoolName" filterable remote allow-create default-first-option
                     :remote-method="searchSchools" :loading="schoolLoading"
                     placeholder="输入关键字搜索院校，也可直接输入" style="width: 100%">
            <el-option v-for="s in schoolOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item label="专业名称">
          <el-select v-model="itemForm.majorName" filterable remote allow-create default-first-option
                     :remote-method="searchMajors" :loading="majorLoading"
                     placeholder="输入关键字搜索专业，也可直接输入" style="width: 100%">
            <el-option v-for="m in majorOptions" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>
        <el-form-item label="专业组">
          <el-input v-model="itemForm.majorGroup" placeholder="如：（201）" />
        </el-form-item>
        <el-form-item label="批次">
          <el-select v-model="itemForm.batch" filterable clearable allow-create default-first-option
                     placeholder="请选择或输入批次" style="width: 100%">
            <el-option v-for="b in batchOptions" :key="b" :label="b" :value="b" />
          </el-select>
        </el-form-item>
        <el-form-item label="选科要求">
          <el-select v-model="itemForm.subjectRequirement" filterable clearable allow-create default-first-option
                     placeholder="请选择或输入选科要求" style="width: 100%">
            <el-option v-for="s in subjectOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="itemForm.remark" />
        </el-form-item>
        <el-alert type="info" :closable="false" show-icon
                  title="保存后系统会自动调用概率内核评估录取概率，并给出冲/稳/保分档。" />
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingItem" @click="saveItem">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import {
  addPlanItem, createPlan, deletePlan, deletePlanItem, getPlan, listPlans,
  recomputePlan, sortPlanItems, submitPlan, updatePlan, updatePlanItem
} from '../api/recommend'
import { getMajorPage, getUniversityPage, getScoreFilters, getMajorFilters, getScoreToRank, getRankToScore } from '../api/data'
import { useLoginGate } from '../composables/useLoginGate'

const auth = useAuthStore()
const { ensureLogin } = useLoginGate()
const provinces = ['北京', '天津', '河北', '山西', '内蒙古', '辽宁', '吉林', '黑龙江', '上海', '江苏', '浙江',
  '安徽', '福建', '江西', '山东', '河南', '湖北', '湖南', '广东', '广西', '海南', '重庆', '四川', '贵州',
  '云南', '西藏', '陕西', '甘肃', '青海', '宁夏', '新疆']
const categories = ['物理类', '历史类', '理科', '文科', '综合']

const plans = ref([])
const currentPlanId = ref(null)
const detail = ref({ items: [], gradient: {} })
const saving = ref(false)
const planForm = reactive({
  name: '', province: '广东', examYear: 2025, category: '物理类',
  score: null, rankNo: null, remark: ''
})

const dialogVisible = ref(false)
const editingItemId = ref(null)
const savingItem = ref(false)
const itemForm = reactive({
  schoolName: '', majorName: '', majorGroup: '', batch: '', subjectRequirement: '', remark: ''
})
const schoolOptions = ref([])
const majorOptions = ref([])
const schoolLoading = ref(false)
const majorLoading = ref(false)
const batchOptions = ref([])
const subjectOptions = ref([])
const dragIndex = ref(-1)
let planInputSource = 'score'

const items = computed(() => detail.value.items || [])
const gradient = computed(() => detail.value.gradient || { total: 0, chong: 0, wen: 0, bao: 0, unknown: 0, riskLevel: '—', tips: [] })
const isStudent = computed(() => auth.role === 'STUDENT')
const isParent = computed(() => auth.role === 'PARENT')
const isConfirmed = computed(() => detail.value.status === 'CONFIRMED')
const planEditable = computed(() => !!currentPlanId.value && !isConfirmed.value)
const canSubmit = computed(() => isStudent.value && planEditable.value && items.value.length > 0)

function bucketType(bucket) {
  return bucket === '冲' ? 'danger' : bucket === '稳' ? 'warning' : 'success'
}

function bucketClass(bucket) {
  return bucket === '冲' ? 'order-chong' : bucket === '稳' ? 'order-wen' : bucket === '保' ? 'order-bao' : ''
}

async function loadPlans() {
  if (!auth.isLoggedIn) {
    plans.value = []
    return
  }
  plans.value = await listPlans()
  if (!currentPlanId.value && plans.value.length) {
    await selectPlan(plans.value[0].id)
  } else if (currentPlanId.value && plans.value.length && !plans.value.some((p) => p.id === currentPlanId.value)) {
    currentPlanId.value = plans.value[0].id
    await loadDetail()
  }
}

async function selectPlan(id) {
  currentPlanId.value = id
  await loadDetail()
}

async function loadDetail() {
  if (!currentPlanId.value) return
  const data = await getPlan(currentPlanId.value)
  detail.value = data
  Object.assign(planForm, {
    name: data.name || '',
    province: data.province || '广东',
    examYear: data.examYear || 2025,
    category: data.category || '物理类',
    score: data.score ?? null,
    rankNo: data.rankNo ?? null,
    remark: data.remark || ''
  })
  planInputSource = 'score'
}

function onNewPlan() {
  currentPlanId.value = null
  detail.value = { items: [], gradient: { total: 0, chong: 0, wen: 0, bao: 0, unknown: 0, riskLevel: '空方案', tips: [] } }
  Object.assign(planForm, {
    name: '', province: '广东', examYear: 2025, category: '物理类',
    score: null, rankNo: null, remark: ''
  })
}

async function savePlan() {
  if (!(await ensureLogin('登录后才能保存志愿方案'))) {
    return
  }
  if (!planForm.name || !planForm.name.trim()) {
    ElMessage.warning('请填写方案名称')
    return
  }
  saving.value = true
  try {
    await syncPlanScoreRank()
    const payload = { ...planForm }
    if (currentPlanId.value) {
      await updatePlan(currentPlanId.value, payload)
      ElMessage.success('方案已保存，志愿概率已按新的分数/位次重新评估')
      await loadDetail()
    } else {
      const created = await createPlan(payload)
      currentPlanId.value = created.id
      detail.value = created
      ElMessage.success('方案已创建')
      await loadDetail()
    }
    await loadPlans()
  } finally {
    saving.value = false
  }
}

/** 分数/位次联动：用户改分数则换算位次，改位次则反推分数。 */
async function syncPlanScoreRank() {
  if (!planForm.province || !planForm.category) {
    return
  }
  try {
    if (planInputSource === 'rank' && planForm.rankNo != null) {
      const data = await getRankToScore({
        province: planForm.province,
        examYear: planForm.examYear,
        category: planForm.category,
        rank: planForm.rankNo
      })
      if (data?.scoreValue != null) {
        planForm.score = Number(data.scoreValue)
      }
    } else if (planForm.score != null) {
      const data = await getScoreToRank({
        province: planForm.province,
        examYear: planForm.examYear,
        category: planForm.category,
        score: planForm.score
      })
      if (data?.cumulativeCount != null) {
        planForm.rankNo = Number(data.cumulativeCount)
      }
    }
  } catch (e) {
    // 一分一段缺失时保留原输入，后端保存时会再次尝试校正
  }
}

async function onPlanScoreChange() {
  planInputSource = 'score'
  await syncPlanScoreRank()
}

async function onPlanRankChange() {
  planInputSource = 'rank'
  await syncPlanScoreRank()
}

/** 添加/编辑志愿前先把方案分数、位次等上下文保存，避免用旧方案分数评估新志愿。 */
async function persistPlanContextIfChanged() {
  if (!currentPlanId.value) {
    return
  }
  const current = detail.value || {}
  const changed = ['province', 'examYear', 'category', 'score', 'rankNo'].some((key) => {
    const formValue = planForm[key] ?? null
    const savedValue = current[key] ?? null
    return String(formValue) !== String(savedValue)
  })
  if (!changed) {
    return
  }
  await syncPlanScoreRank()
  const data = await updatePlan(currentPlanId.value, { ...planForm })
  detail.value = data
  await loadPlans()
}

function itemFilterYear() {
  return planForm.examYear === 2026 ? 2025 : planForm.examYear
}

function filterItemSubjects(list) {
  const category = planForm.category || ''
  if (category.includes('物理')) {
    return list.filter((s) => s.startsWith('首选物理'))
  }
  if (category.includes('历史')) {
    return list.filter((s) => s.startsWith('首选历史'))
  }
  return list
}

async function loadItemFilterOptions() {
  try {
    const [scoreData, majorData] = await Promise.all([
      getScoreFilters({ province: planForm.province || undefined, examYear: itemFilterYear() || undefined }),
      getMajorFilters({ province: planForm.province || undefined, examYear: itemFilterYear() || undefined })
    ])
    batchOptions.value = [...new Set((scoreData.batches || []).map((o) => o.value))]
    subjectOptions.value = filterItemSubjects(
      [...new Set((majorData.subjectRequirements || []).map((o) => o.value))]
    )
  } catch (e) {
    // 下拉加载失败时保留已输入值，用户仍可手动填写
  }
}

async function submitCurrentPlan() {
  if (!(await ensureLogin('登录后才能提交正式志愿方案'))) {
    return
  }
  try {
    await ElMessageBox.confirm('确认提交正式志愿方案？提交后方案只读，不可修改。', '确认提交', {
      type: 'warning', confirmButtonText: '确认提交', cancelButtonText: '再想想'
    })
  } catch (e) {
    return
  }
  const data = await submitPlan(currentPlanId.value)
  detail.value = data
  ElMessage.success('方案已确认提交')
  await loadPlans()
}

async function removePlan() {
  if (!(await ensureLogin('登录后才能删除志愿方案'))) {
    return
  }
  try {
    await ElMessageBox.confirm('确定删除该草稿方案及其全部志愿吗？', '删除方案', { type: 'warning' })
  } catch (e) {
    return
  }
  await deletePlan(currentPlanId.value)
  currentPlanId.value = null
  detail.value = { items: [], gradient: {} }
  onNewPlan()
  await loadPlans()
  ElMessage.success('方案已删除')
}

async function recompute() {
  if (!(await ensureLogin('登录后才能重新评估志愿方案'))) {
    return
  }
  const data = await recomputePlan(currentPlanId.value)
  detail.value = data
  ElMessage.success('已重新评估全部志愿')
  await loadPlans()
}

async function openItemDialog(item) {
  if (!auth.isLoggedIn) {
    ensureLogin('登录后才能添加或编辑志愿')
    return
  }
  editingItemId.value = item ? item.id : null
  Object.assign(itemForm, {
    schoolName: item?.schoolName || '',
    majorName: item?.majorName || '',
    majorGroup: item?.majorGroup || '',
    batch: item?.batch || '',
    subjectRequirement: item?.subjectRequirement || '',
    remark: item?.remark || ''
  })
  schoolOptions.value = item?.schoolName ? [item.schoolName] : []
  majorOptions.value = item?.majorName ? [item.majorName] : []
  await loadItemFilterOptions()
  dialogVisible.value = true
}

async function searchSchools(keyword) {
  if (!keyword || !keyword.trim()) return
  schoolLoading.value = true
  try {
    const data = await getUniversityPage({ keyword: keyword.trim(), page: 1, size: 20 })
    schoolOptions.value = (data.records || []).map((r) => r.schoolName)
  } finally {
    schoolLoading.value = false
  }
}

async function searchMajors(keyword) {
  if (!keyword || !keyword.trim()) return
  majorLoading.value = true
  try {
    const data = await getMajorPage({
      keyword: keyword.trim(),
      province: planForm.province || undefined,
      examYear: planForm.examYear || undefined,
      category: planForm.category || undefined,
      page: 1,
      size: 20
    })
    majorOptions.value = (data.records || []).map((r) => r.majorName)
  } finally {
    majorLoading.value = false
  }
}

async function saveItem() {
  if (!(await ensureLogin('登录后才能保存志愿'))) {
    return
  }
  if (!itemForm.schoolName || !itemForm.schoolName.trim()) {
    ElMessage.warning('请填写院校名称')
    return
  }
  savingItem.value = true
  try {
    await persistPlanContextIfChanged()
    const payload = { ...itemForm }
    let data
    if (editingItemId.value) {
      data = await updatePlanItem(currentPlanId.value, editingItemId.value, payload)
    } else {
      data = await addPlanItem(currentPlanId.value, payload)
    }
    detail.value = data
    dialogVisible.value = false
    ElMessage.success('志愿已保存并完成概率评估')
    await loadPlans()
  } finally {
    savingItem.value = false
  }
}

async function removeItem(item) {
  if (!(await ensureLogin('登录后才能删除志愿'))) {
    return
  }
  try {
    await ElMessageBox.confirm(`确定删除志愿「${item.schoolName} ${item.majorName || ''}」吗？`, '删除志愿', { type: 'warning' })
  } catch (e) {
    return
  }
  const data = await deletePlanItem(currentPlanId.value, item.id)
  detail.value = data
  await loadPlans()
}

async function move(index, offset) {
  if (!(await ensureLogin('登录后才能调整志愿顺序'))) {
    return
  }
  const target = index + offset
  if (target < 0 || target >= items.value.length) return
  const list = [...items.value]
  const [moved] = list.splice(index, 1)
  list.splice(target, 0, moved)
  await persistOrder(list.map((x) => x.id))
}

function onDragStart(index) {
  dragIndex.value = index
}

async function onDrop(index) {
  if (dragIndex.value < 0 || dragIndex.value === index) {
    dragIndex.value = -1
    return
  }
  const list = [...items.value]
  const [moved] = list.splice(dragIndex.value, 1)
  list.splice(index, 0, moved)
  dragIndex.value = -1
  await persistOrder(list.map((x) => x.id))
}

async function persistOrder(itemIds) {
  if (!(await ensureLogin('登录后才能调整志愿顺序'))) {
    return
  }
  const data = await sortPlanItems(currentPlanId.value, itemIds)
  detail.value = data
  ElMessage.success('志愿顺序已更新')
}

onMounted(() => {
  if (auth.isLoggedIn) {
    loadPlans()
  }
})
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.plan-card {
  margin-bottom: 16px;
}
.guest-tip {
  margin-bottom: 12px;
}
.parent-tip {
  margin-bottom: 12px;
}
.parent-link {
  color: #409eff;
  margin: 0 2px;
}
.plan-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.plan-item {
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 8px 10px;
  cursor: pointer;
  transition: all 0.15s;
}
.plan-item:hover {
  border-color: #409eff;
}
.plan-item.active {
  border-color: #409eff;
  background: #ecf5ff;
}
.plan-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
  font-size: 14px;
}
.plan-meta {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}
.risk {
  color: #e6a23c;
  margin-left: 6px;
}
.form-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 8px;
}
.volunteer-card {
  min-height: 520px;
}
.gradient-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.risk-label {
  color: #606266;
  font-size: 13px;
  margin-left: 6px;
}
.volunteer-list {
  list-style: none;
  margin: 0;
  padding: 0;
}
.volunteer-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  margin-bottom: 8px;
  background: #fff;
  cursor: grab;
}
.volunteer-item.dragging {
  opacity: 0.5;
}
.drag-handle {
  color: #c0c4cc;
  font-size: 14px;
  cursor: grab;
}
.order {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: #f0f2f5;
  color: #606266;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 600;
  flex-shrink: 0;
}
.order-chong {
  background: #fef0f0;
  color: #f56c6c;
}
.order-wen {
  background: #fdf6ec;
  color: #e6a23c;
}
.order-bao {
  background: #f0f9eb;
  color: #67c23a;
}
.vol-info {
  flex: 1;
  min-width: 0;
}
.vol-school {
  font-weight: 600;
  font-size: 14px;
  color: #303133;
}
.group {
  color: #909399;
  font-size: 12px;
  font-weight: normal;
  margin-left: 4px;
}
.vol-major {
  color: #909399;
  font-size: 12px;
  margin-top: 2px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.vol-eval {
  width: 120px;
  text-align: right;
  flex-shrink: 0;
}
.prob {
  color: #303133;
  font-weight: 600;
  margin-left: 6px;
}
.muted {
  color: #c0c4cc;
}
.predicted {
  color: #909399;
  font-size: 12px;
  margin-top: 2px;
}
.ops {
  flex-shrink: 0;
}
.tips {
  margin-top: 12px;
}
.tip {
  margin-bottom: 6px;
}
</style>
