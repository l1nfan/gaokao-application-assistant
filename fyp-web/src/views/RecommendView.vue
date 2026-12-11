<template>
  <div>
    <el-card class="pref-card">
      <template #header>
        <div class="card-header">
          <span>智能志愿推荐 <span class="sub">（模块8 · 结合考生档案与偏好，由概率内核生成冲稳保清单）</span></span>
          <div>
            <el-button v-if="auth.isLoggedIn" size="small" @click="loadProfile">读取我的档案</el-button>
            <el-button size="small" type="primary" :loading="generating" @click="generate">生成推荐</el-button>
          </div>
        </div>
      </template>
      <div v-if="aiEnabled" class="ai-entry">
        <div class="ai-entry-head">
          <div>
            <span class="ai-badge">✨ AI</span>
            <b>帮我填条件</b>
            <span class="sub">用一句话描述需求；推荐和概率仍由系统概率引擎计算</span>
          </div>
          <el-button link type="primary" class="ai-toggle" @click="aiOpen = !aiOpen">
            {{ aiOpen ? '收起' : '展开' }}
          </el-button>
        </div>
        <div v-if="aiOpen" class="ai-entry-body">
          <el-input v-model="aiText" type="textarea" :rows="2" maxlength="500" show-word-limit
                    placeholder="例如：广东物理类 600 分，位次 3 万左右，想学计算机，优先省内，冲稳保各 6 个，不要中外合作" />
          <div class="ai-entry-actions">
            <span class="ai-privacy">仅发送省份、分数、位次与偏好，不发送姓名和手机号</span>
            <el-button size="small" @click="aiOpen = false">取消</el-button>
            <el-button size="small" type="primary" :loading="aiParsing" @click="parseIntent">解析条件</el-button>
          </div>
          <el-alert v-if="aiIntentError" type="warning" :closable="false" show-icon :title="aiIntentError" />
          <div v-if="aiParsed" class="ai-parse-result">
            <div class="ai-parse-reply">{{ aiParsed.reply }}</div>
            <div class="ai-tags">
              <el-tag v-for="item in aiParsed.recognized" :key="item" size="small" type="success" effect="plain">
                {{ item }}
              </el-tag>
            </div>
            <el-alert v-if="aiParsed.unsupported?.length" type="info" :closable="false" show-icon
                      :title="`暂不支持：${aiParsed.unsupported.join('；')}`" />
            <el-button type="primary" size="small" @click="applyAiIntent">按这些条件生成</el-button>
          </div>
        </div>
      </div>
      <el-form :model="form" inline label-width="76px" size="small">
        <el-form-item label="考生省份">
          <el-select v-model="form.province" clearable style="width: 110px" placeholder="请选择"
                     @change="onProvinceChange">
            <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
        <el-form-item label="参考年份">
          <el-select v-model="form.examYear" style="width: 100px" @change="onProvinceChange">
            <el-option v-for="y in years" :key="y" :label="y + ' 年'" :value="y" />
          </el-select>
        </el-form-item>
        <el-form-item label="科类">
          <el-select v-model="form.category" style="width: 110px" placeholder="请选择"
                     @change="onCategoryChange">
            <el-option v-for="c in categoryOptions" :key="c" :label="c" :value="c" />
          </el-select>
        </el-form-item>
        <el-form-item label="分数">
          <el-input-number v-model="form.score" :min="0" :max="750" :controls="false" style="width: 100px" />
        </el-form-item>
        <el-form-item label="位次">
          <el-input-number v-model="form.rank" :min="1" :controls="false" style="width: 110px" />
        </el-form-item>
        <el-form-item label="专业倾向">
          <el-select v-model="form.majorKeyword" filterable clearable remote allow-create default-first-option
                     :remote-method="searchMajors" :loading="majorLoading"
                     placeholder="选择或输入专业" style="width: 150px" @change="generate">
            <el-option v-for="m in majorOptions" :key="m" :label="m" :value="m" />
          </el-select>
        </el-form-item>
        <el-form-item label="院校倾向">
          <el-select v-model="form.schoolKeyword" filterable clearable remote allow-create default-first-option
                     :remote-method="searchSchools" :loading="schoolLoading"
                     placeholder="选择或输入院校" style="width: 150px" @change="generate">
            <el-option v-for="s in schoolOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item label="地域偏好">
          <el-select v-model="form.schoolProvince" clearable style="width: 110px" placeholder="不限">
            <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
        <el-form-item label="批次">
          <el-select v-model="form.batch" clearable placeholder="不限" style="width: 130px" @change="generate">
            <el-option v-for="b in batchOptions" :key="b" :label="b" :value="b" />
          </el-select>
        </el-form-item>
        <el-form-item label="选科要求">
          <el-select v-model="form.subjectRequirement" clearable placeholder="不限" style="width: 210px" @change="generate">
            <el-option v-for="s in subjectOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item label="层次">
          <el-checkbox v-model="only985" :true-value="1" :false-value="null">985</el-checkbox>
          <el-checkbox v-model="only211" :true-value="1" :false-value="null">211</el-checkbox>
        </el-form-item>
        <el-form-item label="过滤">
          <el-checkbox v-model="form.excludeSpecial">排除中外合作/国际班</el-checkbox>
        </el-form-item>
        <el-form-item label="每档数量">
          <el-input-number v-model="form.limitPerLayer" :min="3" :max="30" :step="1" style="width: 90px" />
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" show-icon
                title="数据覆盖 2022–2026；2026 年已补广东一分一段、控制线、本科批投档线及深圳大学公开的专业级数据，其余专业明细仍以 2022–2025 为主，筛选选项按最近可用专业数据兜底。选科要求是招生专业要求，不是考生自己的选科组合，不确定时选“不限”。" />
      <el-alert v-if="yearAdjusted" type="warning" :closable="false" show-icon class="guest-tip"
                :title="`档案高考年份 ${yearAdjusted} 超出当前数据范围，已按 ${DATA_MAX_YEAR} 参考年计算`" />
      <el-alert v-if="!auth.isLoggedIn" type="warning" :closable="false" show-icon class="guest-tip"
                title="游客体验：填写分数/位次后可直接生成推荐；加入志愿表需要登录或注册。" />
    </el-card>

    <el-card v-if="result" class="result-card" v-loading="generating">
      <template #header>
        <div class="card-header">
          <span>
            推荐结果 · 考生 {{ result.candidate.province }} {{ result.candidate.examYear }} {{ result.candidate.category }}
            {{ result.candidate.score ?? '—' }} 分 / {{ result.candidate.rank }} 位
          </span>
          <span class="sub">候选池 {{ result.candidatePool }} 个院校专业，命中 {{ result.matchedCount }} 个</span>
        </div>
      </template>
      <el-alert v-if="result.historyMappingNote" type="warning" show-icon :closable="false"
                :title="result.historyMappingNote" class="history-note" />
      <el-alert v-if="preferencesText" type="success" show-icon :closable="false"
                :title="preferencesText" class="history-note" />
      <div class="ai-explain-card">
        <div class="ai-explain-head">
          <div>
            <span class="ai-badge">✨ AI</span>
            <b>解读本次结果</b>
            <span class="sub">AI 只解读已有数据，不重新计算概率</span>
          </div>
          <el-button size="small" type="primary" plain :loading="aiExplaining" @click="explainResult">
            {{ aiExplain ? '重新解读' : '生成解读' }}
          </el-button>
        </div>
        <el-alert v-if="aiExplainError" type="warning" :closable="false" show-icon :title="aiExplainError" />
        <div v-if="aiExplain" class="ai-explain-body">
          <p class="ai-summary">{{ aiExplain.summary }}</p>
          <p v-if="aiExplain.positioning" class="ai-positioning">{{ aiExplain.positioning }}</p>
          <div v-for="layer in aiExplain.layerInsights" :key="layer.label" class="ai-insight">
            <b>{{ layer.label }}：</b>{{ layer.insight }}
          </div>
          <div v-if="aiExplain.suggestions?.length" class="ai-suggestions">
            <div class="ai-section-title">可尝试的调整</div>
            <div v-for="(s, i) in aiExplain.suggestions" :key="i" class="ai-suggestion">
              <b>{{ s.title }}</b>
              <span>{{ s.detail }}</span>
            </div>
          </div>
          <div v-if="aiExplain.dataNotes?.length" class="ai-data-notes">
            数据说明：{{ aiExplain.dataNotes.join('；') }}
          </div>
          <div class="ai-disclaimer">{{ aiExplain.disclaimer }}</div>
        </div>
      </div>
      <el-row :gutter="16">
        <el-col v-for="layer in layerCards" :key="layer.key" :span="8">
          <el-card class="layer-card" :class="'layer-' + layer.key">
            <template #header>
              <div class="layer-header">
                <span class="layer-label">{{ layer.label }}</span>
                <span class="layer-count">{{ layer.data.count }} 个</span>
              </div>
            </template>
            <el-empty v-if="layer.data.count === 0" description="暂无该档推荐" :image-size="50" />
            <div v-for="item in layer.data.items" :key="layer.key + item.schoolName + item.majorName" class="rec-item">
              <div class="rec-title">
                <b>{{ item.schoolName }}</b>
                <el-tag v-if="item.is985 === 1" size="small" type="danger">985</el-tag>
                <el-tag v-if="item.is211 === 1" size="small" type="warning">211</el-tag>
                <el-tag size="small" :type="layer.tagType">{{ item.bucket }}</el-tag>
              </div>
              <div class="rec-line">{{ item.majorName }} · {{ item.batch || '—' }} · {{ item.schoolProvince || '—' }}</div>
              <div class="rec-line">
                概率 <b class="rec-prob">{{ item.probabilityPercent }}%</b>
                · 预测门槛 {{ item.predictedRank }} 位
                · {{ item.baseYear }} 年 {{ item.baseMinScore }} 分 / {{ item.baseMinRank }} 位
              </div>
              <div class="rec-actions">
                <el-button size="small" type="primary" plain @click="openAddDialog(item)">加入志愿表</el-button>
              </div>
            </div>
          </el-card>
        </el-col>
      </el-row>
    </el-card>
    <el-card v-else class="empty-card" v-loading="generating">
      <el-alert v-if="generating" type="info" :closable="false" show-icon class="err-alert"
                title="正在读取档案与筛选选项，并生成推荐结果，请稍候…" />
      <el-alert v-if="errorHint" type="error" :closable="false" show-icon :title="errorHint" class="err-alert" />
      <el-alert type="info" :closable="false" show-icon class="err-alert"
                title="提示：不同省份高考科类不同（新高考：物理类/历史类；旧高考：理科/文科；综合改革：综合）。切换科类后，选科要求会自动重置。" />
      <el-empty description="填写考生信息与偏好后，点击「生成推荐」" :image-size="80" />
    </el-card>

    <el-dialog v-model="addDialogVisible" title="加入志愿表" width="460px">
      <div class="add-summary">
        将 <b>{{ addItem?.schoolName }}</b> · {{ addItem?.majorName }} 加入方案：
      </div>
      <el-form label-width="90px" size="small">
        <el-form-item label="选择方案">
          <el-select v-model="targetPlanId" placeholder="请选择方案" style="width: 100%">
            <el-option v-for="p in plans" :key="p.id" :label="`${p.name}（${p.status === 'CONFIRMED' ? '已确认' : '草稿'}）`"
                       :value="p.id" :disabled="p.status === 'CONFIRMED'" />
          </el-select>
        </el-form-item>
        <el-form-item label="或新建方案">
          <el-input v-model="newPlanName" placeholder="输入新方案名称，保存时自动创建" />
        </el-form-item>
      </el-form>
      <div v-if="plans.length === 0" class="add-tip">
        还没有方案，可直接填写上方「新建方案」名称，系统会自动创建并加入该志愿。
      </div>
      <template #footer>
        <el-button @click="addDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="adding" @click="confirmAdd">确认加入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createPlan, addPlanItem, getRecommendations, listPlans, getAiStatus, parseAiIntent, explainRecommendation } from '../api/recommend'
import { getMyProfile, listMyStudents } from '../api/auth'
import { useAuthStore } from '../stores/auth'
import { useLoginGate } from '../composables/useLoginGate'
import { getMajorFilters, getMajorPage, getScoreFilters, getUniversityPage } from '../api/data'

const provinces = ['北京', '天津', '河北', '山西', '内蒙古', '辽宁', '吉林', '黑龙江', '上海', '江苏', '浙江',
  '安徽', '福建', '江西', '山东', '河南', '湖北', '湖南', '广东', '广西', '海南', '重庆', '四川', '贵州',
  '云南', '西藏', '陕西', '甘肃', '青海', '宁夏', '新疆']
const years = [2026, 2025, 2024, 2023, 2022]
const DATA_MAX_YEAR = 2026
const yearAdjusted = ref(null)
const categoryOptions = ref(['物理类', '历史类', '理科', '文科', '综合'])
const batchOptions = ref([])
const subjectOptions = ref([])
const majorOptions = ref([])
const schoolOptions = ref([])
const majorLoading = ref(false)
const schoolLoading = ref(false)

const form = reactive({
  province: '广东', examYear: 2025, category: '物理类', score: null, rank: null,
  majorKeyword: '', schoolKeyword: '', schoolProvince: '', batch: '本科批',
  subjectRequirement: '', excludeSpecial: true, limitPerLayer: 6
})
const only985 = ref(null)
const only211 = ref(null)
const generating = ref(false)
const result = ref(null)
const errorHint = ref('')

// AI 条件解析与结果解读（嵌入当前推荐页，不新增页面）
const aiEnabled = ref(false)
const aiOpen = ref(false)
const aiText = ref('')
const aiParsing = ref(false)
const aiParsed = ref(null)
const aiIntentError = ref('')
const aiExplaining = ref(false)
const aiExplain = ref(null)
const aiExplainError = ref('')
const preferencesText = computed(() => {
  const applied = result.value?.preferencesApplied
  if (!applied) return ''
  const parts = []
  if (applied.provinces?.length) parts.push('意向省份：' + applied.provinces.join('、'))
  if (applied.majors?.length) parts.push('意向专业：' + applied.majors.join('、'))
  return parts.length ? '已应用家庭偏好 · ' + parts.join('；') : ''
})

const plans = ref([])
const addDialogVisible = ref(false)
const addItem = ref(null)
const targetPlanId = ref(null)
const newPlanName = ref('')
const adding = ref(false)
const auth = useAuthStore()
const { ensureLogin } = useLoginGate()

const layerCards = computed(() => {
  if (!result.value) return []
  return [
    { key: 'chong', label: '冲', tagType: 'danger', data: result.value.layers.chong },
    { key: 'wen', label: '稳', tagType: 'warning', data: result.value.layers.wen },
    { key: 'bao', label: '保', tagType: 'success', data: result.value.layers.bao }
  ]
})

async function loadProfile() {
  if (!auth.isLoggedIn) {
    return
  }
  try {
    let data
    if (auth.role === 'PARENT') {
      // 家长没有自己的考生档案，自动读取第一个已绑定考生的档案（只读）
      const students = await listMyStudents()
      if (!students || students.length === 0) {
        ElMessage.warning('家长账号尚未绑定考生，请先到“绑定的考生”页面绑定')
        return
      }
      data = students[0].profile
      if (!data) {
        ElMessage.warning('已绑定考生尚未填写档案，请让考生先完善档案')
        return
      }
    } else {
      data = await getMyProfile()
    }
    if (data) {
      form.province = data.province || form.province
      const profileYear = Number(data.examYear)
      if (profileYear > DATA_MAX_YEAR) {
        yearAdjusted.value = profileYear
        form.examYear = DATA_MAX_YEAR
      } else if (profileYear) {
        yearAdjusted.value = null
        form.examYear = profileYear
      }
      form.category = data.category || form.category
      form.score = data.score ?? form.score
      form.rank = data.rankNo ?? form.rank
      if (data.targetBatch) form.batch = data.targetBatch
    }
  } catch (e) {
    ElMessage.warning(auth.role === 'PARENT' ? '读取孩子档案失败，请手动填写分数与位次' : '当前账号没有考生档案，请手动填写')
  }
}

/** 2026 目标年暂无专业级录取明细，筛选下拉用最近有专业数据的 2025 兜底。 */
function filterDataYear() {
  return form.examYear === DATA_MAX_YEAR ? DATA_MAX_YEAR - 1 : form.examYear
}

/** 按省份动态加载实际存在的科类（避免选到该省没有的科类）。 */
async function loadCategoryOptions() {
  try {
    const data = await getScoreFilters({
      province: form.province || undefined,
      examYear: filterDataYear() || undefined
    })
    const list = (data.categories || []).map((o) => o.value)
    categoryOptions.value = list
  } catch (e) {
    // 请求失败时保留当前选项，不把用户已选科类清空
    return
  }
  if (categoryOptions.value.length && !categoryOptions.value.includes(form.category)) {
    form.category = categoryOptions.value[0]
    form.rank = null
  } else if (categoryOptions.value.length === 0) {
    form.category = ''
    form.rank = null
  }
}

/** 按科类过滤选科要求选项（物理类只看"首选物理…"，历史类只看"首选历史…"）。 */
function filterSubjectOptions(list) {
  const category = form.category || ''
  if (category.includes('物理')) {
    return list.filter((s) => s.startsWith('首选物理'))
  }
  if (category.includes('历史')) {
    return list.filter((s) => s.startsWith('首选历史'))
  }
  return list.filter((s) => !s.startsWith('首选物理') && !s.startsWith('首选历史'))
}

/** 加载批次与选科要求下拉选项（随省份/年份/科类动态变化）。 */
async function loadFilterOptions() {
  try {
    const [scoreData, majorData] = await Promise.all([
      getScoreFilters({ province: form.province || undefined, examYear: filterDataYear() || undefined }),
      getMajorFilters({ province: form.province || undefined, examYear: filterDataYear() || undefined })
    ])
    batchOptions.value = (scoreData.batches || []).map((o) => o.value)
    if (batchOptions.value.length === 0) {
      // 2026 目前只有一分一段/投档线，没有专业级筛选器；保留常用批次可选
      batchOptions.value = ['本科批', '专科批']
    }
    subjectOptions.value = filterSubjectOptions((majorData.subjectRequirements || []).map((o) => o.value))
  } catch (e) {
    // 下拉选项加载失败时保持为空（用户仍可直接输入）
  }
  if (form.batch && batchOptions.value.length && !batchOptions.value.includes(form.batch)) {
    form.batch = ''
  }
  if (form.subjectRequirement && subjectOptions.value.length && !subjectOptions.value.includes(form.subjectRequirement)) {
    form.subjectRequirement = ''
  }
}

/** 专业倾向下拉：默认加载热门专业，输入关键字时远程搜索。 */
async function searchMajors(keyword) {
  majorLoading.value = true
  try {
    const data = await getMajorPage({
      keyword: keyword && keyword.trim() ? keyword.trim() : undefined,
      province: form.province || undefined,
      examYear: filterDataYear() || undefined,
      category: form.category || undefined,
      sortBy: 'schoolCount',
      page: 1,
      size: 50
    })
    majorOptions.value = (data.records || []).map((r) => r.majorName)
  } finally {
    majorLoading.value = false
  }
}

/** 院校倾向下拉：默认加载综合排名靠前的院校，输入关键字时远程搜索。 */
async function searchSchools(keyword) {
  schoolLoading.value = true
  try {
    const data = await getUniversityPage({
      keyword: keyword && keyword.trim() ? keyword.trim() : undefined,
      sortBy: 'master',
      page: 1,
      size: 50
    })
    schoolOptions.value = (data.records || []).map((r) => r.schoolName)
  } finally {
    schoolLoading.value = false
  }
}

async function onCategoryChange() {
  // 位次与科类强相关，切换科类后清空位次（后端会用分数重新换算）
  form.rank = null
  form.subjectRequirement = ''
  await loadFilterOptions()
  await searchMajors()
  await generate()
}

async function onProvinceChange() {
  // 省份/年份变化时先清空旧科类与位次，避免沿用上一个省份的科类（如艺术类）
  form.rank = null
  form.category = ''
  form.subjectRequirement = ''
  await loadCategoryOptions()
  await Promise.all([loadFilterOptions(), searchMajors()])
  await generate()
}

function buildRecommendRequest() {
  return {
    province: form.province,
    category: form.category,
    examYear: form.examYear,
    score: form.score ?? undefined,
    rank: form.rank ?? undefined,
    majorKeyword: form.majorKeyword || undefined,
    schoolKeyword: form.schoolKeyword || undefined,
    schoolProvince: form.schoolProvince || undefined,
    batch: form.batch || undefined,
    subjectRequirement: form.subjectRequirement || undefined,
    is985: only985.value ?? undefined,
    is211: only211.value ?? undefined,
    excludeSpecial: form.excludeSpecial,
    limitPerLayer: form.limitPerLayer
  }
}

async function loadAiStatus() {
  try {
    const data = await getAiStatus()
    aiEnabled.value = data?.enabled === true
  } catch (e) {
    aiEnabled.value = false
  }
}

async function parseIntent() {
  if (!aiText.value.trim()) {
    ElMessage.warning('请先输入一句志愿需求')
    return
  }
  aiParsing.value = true
  aiIntentError.value = ''
  aiParsed.value = null
  try {
    aiParsed.value = await parseAiIntent(aiText.value.trim(), buildRecommendRequest())
  } catch (e) {
    aiIntentError.value = e?.message ? String(e.message) : 'AI 解析失败，请稍后重试或手动填写'
  } finally {
    aiParsing.value = false
  }
}

async function applyAiIntent() {
  if (!aiParsed.value?.conditions) {
    return
  }
  const c = aiParsed.value.conditions
  for (const key of ['province', 'category', 'examYear', 'score', 'rank', 'majorKeyword',
    'schoolKeyword', 'schoolProvince', 'batch', 'subjectRequirement', 'excludeSpecial', 'limitPerLayer']) {
    if (Object.prototype.hasOwnProperty.call(c, key)) {
      form[key] = c[key]
    }
  }
  only985.value = c.is985 ?? null
  only211.value = c.is211 ?? null
  await loadCategoryOptions()
  if (categoryOptions.value.length && !categoryOptions.value.includes(form.category)) {
    const fallback = categoryOptions.value[0]
    ElMessage.warning(`该省份/年份暂无“${form.category}”科类数据，已切换为“${fallback}”`)
    form.category = fallback
  }
  aiOpen.value = false
  aiParsed.value = null
  aiText.value = ''
  await generate()
}

async function explainResult() {
  if (!result.value) {
    return
  }
  aiExplaining.value = true
  aiExplainError.value = ''
  try {
    aiExplain.value = await explainRecommendation(buildRecommendRequest())
  } catch (e) {
    aiExplainError.value = e?.message ? String(e.message) : 'AI 解读失败，请稍后重试'
  } finally {
    aiExplaining.value = false
  }
}

async function generate() {
  if (!form.province || !form.category || (form.score === null && form.rank === null)) {
    ElMessage.warning('请至少填写省份、科类与分数/位次')
    return
  }
  if (categoryOptions.value.length && !categoryOptions.value.includes(form.category)) {
    ElMessage.warning(`当前可选科类为：${categoryOptions.value.join('、')}，请重新选择科类`)
    return
  }
  generating.value = true
  errorHint.value = ''
  aiExplain.value = null
  aiExplainError.value = ''
  try {
    result.value = await getRecommendations(buildRecommendRequest())
  } catch (e) {
    result.value = null
    errorHint.value = e?.message ? String(e.message) : '推荐生成失败，请稍后重试'
  } finally {
    generating.value = false
  }
}

async function loadPlans() {
  if (!auth.isLoggedIn) {
    plans.value = []
    return
  }
  try {
    plans.value = await listPlans()
  } catch (e) {
    plans.value = []
  }
}

async function openAddDialog(item) {
  if (!(await ensureLogin('登录后才能把推荐志愿加入方案'))) {
    return
  }
  addItem.value = item
  newPlanName.value = ''
  targetPlanId.value = plans.value.find((p) => p.status !== 'CONFIRMED')?.id ?? null
  await loadPlans()
  targetPlanId.value = targetPlanId.value || (plans.value.find((p) => p.status !== 'CONFIRMED')?.id ?? null)
  addDialogVisible.value = true
}

async function confirmAdd() {
  if (!auth.isLoggedIn) {
    await ensureLogin('登录后才能把推荐志愿加入方案')
    return
  }
  adding.value = true
  try {
    let planId = targetPlanId.value
    if (newPlanName.value && newPlanName.value.trim()) {
      const created = await createPlan({
        name: newPlanName.value.trim(),
        province: form.province,
        examYear: form.examYear,
        category: form.category,
        score: form.score,
        rankNo: form.rank
      })
      planId = created.id
      newPlanName.value = ''
    }
    if (!planId) {
      ElMessage.warning('请选择方案或填写新方案名称')
      return
    }
    await addPlanItem(planId, {
      schoolName: addItem.value.schoolName,
      majorName: addItem.value.majorName,
      batch: addItem.value.batch,
      subjectRequirement: addItem.value.subjectRequirement
    })
    addDialogVisible.value = false
    await loadPlans()
    ElMessage.success('已加入志愿表')
  } finally {
    adding.value = false
  }
}

onMounted(async () => {
  await loadAiStatus()
  await loadProfile()
  await loadCategoryOptions()
  await Promise.all([loadFilterOptions(), searchMajors(), searchSchools(), loadPlans()])
  if (form.province && form.category && (form.score !== null || form.rank !== null)) {
    generate()
  }
})
</script>

<style scoped>
.pref-card {
  margin-bottom: 16px;
}
.guest-tip {
  margin-top: 8px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}
.sub {
  color: #909399;
  font-size: 12px;
  font-weight: normal;
  margin-left: 6px;
}
.result-card {
  margin-bottom: 16px;
}
.history-note {
  margin-bottom: 12px;
}
.layer-card {
  min-height: 420px;
}
.layer-chong {
  border-top: 3px solid #f56c6c;
}
.layer-wen {
  border-top: 3px solid #e6a23c;
}
.layer-bao {
  border-top: 3px solid #67c23a;
}
.layer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.layer-label {
  font-weight: 700;
  font-size: 16px;
}
.layer-count {
  color: #909399;
  font-size: 12px;
}
.rec-item {
  padding: 10px 0;
  border-bottom: 1px dashed #ebeef5;
}
.rec-title {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.rec-line {
  color: #606266;
  font-size: 12px;
  margin-top: 4px;
  line-height: 1.6;
}
.rec-prob {
  color: #409eff;
  font-size: 14px;
}
.rec-actions {
  margin-top: 6px;
}
.empty-card {
  min-height: 300px;
}
.add-summary {
  margin-bottom: 12px;
  color: #303133;
}
.add-tip {
  color: #909399;
  font-size: 12px;
}
.ai-entry {
  border: 1px solid #d9ecff;
  background: linear-gradient(135deg, #f5f9ff 0%, #fbfdff 100%);
  border-radius: 8px;
  padding: 10px 12px;
  margin-bottom: 14px;
}
.ai-entry-head,
.ai-explain-head {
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
.ai-toggle {
  font-size: 12px;
}
.ai-entry-body {
  margin-top: 10px;
}
.ai-entry-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 8px;
  flex-wrap: wrap;
}
.ai-privacy {
  color: #909399;
  font-size: 12px;
  margin-right: auto;
}
.ai-parse-result {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #d9ecff;
}
.ai-parse-reply {
  color: #606266;
  font-size: 13px;
  margin-bottom: 8px;
}
.ai-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 8px;
}
.ai-explain-card {
  border: 1px solid #e1eaf7;
  border-radius: 8px;
  padding: 12px 14px;
  margin: 4px 0 16px;
  background: #fafcff;
}
.ai-explain-body {
  margin-top: 10px;
  color: #606266;
  font-size: 13px;
  line-height: 1.8;
}
.ai-summary {
  color: #303133;
  font-size: 14px;
  margin: 4px 0 8px;
}
.ai-positioning {
  margin: 0 0 8px;
  color: #606266;
}
.ai-insight {
  padding: 3px 0;
}
.ai-suggestions {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed #e1eaf7;
}
.ai-section-title {
  font-weight: 600;
  color: #303133;
  margin-bottom: 4px;
}
.ai-suggestion {
  padding: 3px 0;
}
.ai-suggestion b {
  margin-right: 6px;
  color: #409eff;
}
.ai-data-notes {
  margin-top: 8px;
  color: #909399;
  font-size: 12px;
}
.ai-disclaimer {
  margin-top: 8px;
  color: #a8abb2;
  font-size: 12px;
}
</style>
