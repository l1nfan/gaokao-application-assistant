<template>
  <div v-loading="loading">
    <el-card class="header-card">
      <div class="header">
        <div>
          <el-button link type="primary" @click="back">← 返回院校列表</el-button>
          <span class="school-name">{{ detail.schoolName }}</span>
          <el-tag v-if="detail.is985" size="small" type="danger">985</el-tag>
          <el-tag v-if="detail.is211" size="small" type="warning">211</el-tag>
          <el-tag v-if="detail.isDoubleFirst" size="small" type="success">双一流</el-tag>
          <el-tag v-if="detail.eduLevel" size="small" type="info">{{ detail.eduLevel }}</el-tag>
          <div v-if="detail.newSchoolName" class="sub">曾用名：{{ detail.newSchoolName }}</div>
        </div>
      </div>
      <el-descriptions :column="3" border class="desc">
        <el-descriptions-item label="综合排名">{{ detail.rankNo ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="所在地">{{ detail.province }}{{ detail.city ? ' · ' + detail.city : '' }}</el-descriptions-item>
        <el-descriptions-item label="院校类型">{{ detail.schoolType ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="隶属单位">{{ detail.affiliation ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="办学性质">{{ detail.ownership ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="一流大学">{{ detail.topUniClass ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="保研率">{{ detail.gradRate ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="硕士点">{{ detail.masterPointCount ?? '—' }} 个</el-descriptions-item>
        <el-descriptions-item label="博士点">{{ detail.doctorPointCount ?? '—' }} 个</el-descriptions-item>
        <el-descriptions-item label="成立时间">{{ detail.foundedYear ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="男女比例">
          {{ detail.femaleRatio ?? '—' }} : {{ detail.maleRatio ?? '—' }}
        </el-descriptions-item>
        <el-descriptions-item label="招办电话">{{ detail.phone ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="电子邮箱">{{ detail.email ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="通讯地址" :span="2">{{ detail.address ?? '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-row :gutter="16">
      <el-col :span="12">
        <el-card class="block-card">
          <template #header>学科评估结果</template>
          <el-empty v-if="disciplineList.length === 0" description="暂无学科评估数据" :image-size="60" />
          <div v-else class="tag-wrap">
            <el-tag v-for="d in disciplineList" :key="d.name" class="eval-tag"
                    :type="tagType(d.value)" effect="plain">
              {{ d.name }} <b>{{ d.value }}</b>
            </el-tag>
          </div>
        </el-card>
      </el-col>
      <el-col :span="12">
        <el-card class="block-card">
          <template #header>特色专业</template>
          <p class="major-line"><span class="label">国家特色专业：</span>{{ detail.nationalSpecialMajor || '—' }}</p>
          <p class="major-line"><span class="label">省特色专业：</span>{{ detail.provincialSpecialMajor || '—' }}</p>
          <el-collapse v-if="detail.intro">
            <el-collapse-item title="学校简介" name="intro">
              <div class="intro">{{ detail.intro }}</div>
            </el-collapse-item>
          </el-collapse>
        </el-card>
      </el-col>
    </el-row>

    <el-card class="score-card">
      <template #header>
        <div class="score-header">
          <span>历年录取数据</span>
          <div class="score-filters">
            <el-select v-model="scoreQuery.province" placeholder="考生省份" style="width: 120px">
              <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
            </el-select>
            <el-select v-model="scoreQuery.category" clearable placeholder="科类（全部）" style="width: 130px">
              <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
            </el-select>
            <el-select v-model="scoreQuery.examYear" clearable placeholder="年份（全部）" style="width: 120px">
              <el-option v-for="y in years" :key="y" :label="y + ' 年'" :value="y" />
            </el-select>
            <el-button type="primary" @click="loadScores">查询</el-button>
          </div>
        </div>
      </template>
      <el-alert type="info" :closable="false" show-icon class="score-tip"
                title="提示：录取数据按考生省份区分，请先选择考生所在省份再查询。" />
      <el-tabs v-model="activeTab">
        <el-tab-pane label="院校专业组录取" name="group">
          <el-table :data="schoolScores" border stripe max-height="460" v-loading="scoreLoading">
            <el-table-column prop="examYear" label="年份" width="70" />
            <el-table-column label="批次" width="100">
              <template #default="{ row }">{{ display(row.batch, '暂无') }}</template>
            </el-table-column>
            <el-table-column label="招生类型" width="100">
              <template #default="{ row }">{{ display(row.enrollType, '暂无') }}</template>
            </el-table-column>
            <el-table-column label="专业组" width="90">
              <template #default="{ row }">{{ display(row.majorGroup, '暂无') }}</template>
            </el-table-column>
            <el-table-column label="选科要求" min-width="150">
              <template #default="{ row }">{{ display(row.subjectRequirement, '暂无') }}</template>
            </el-table-column>
            <el-table-column label="录取人数" width="90">
              <template #default="{ row }">{{ display(row.enrollCount) }}</template>
            </el-table-column>
            <el-table-column label="最低分" width="80">
              <template #default="{ row }">{{ display(row.minScore) }}</template>
            </el-table-column>
            <el-table-column label="最低位次" width="100">
              <template #default="{ row }">{{ display(row.minRank) }}</template>
            </el-table-column>
            <el-table-column label="线差" width="70">
              <template #default="{ row }">{{ display(row.batchLineDiff) }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="分专业录取" name="major">
          <el-table :data="majorScores" border stripe max-height="460" v-loading="scoreLoading">
            <el-table-column prop="examYear" label="年份" width="70" />
            <el-table-column label="批次" width="100">
              <template #default="{ row }">{{ display(row.batch, '暂无') }}</template>
            </el-table-column>
            <el-table-column label="专业名称" min-width="170">
              <template #default="{ row }">
                <el-link type="primary" @click="goMajor(row.majorName)">{{ row.majorName }}</el-link>
              </template>
            </el-table-column>
            <el-table-column label="专业组" width="90">
              <template #default="{ row }">{{ display(row.majorGroup, '暂无') }}</template>
            </el-table-column>
            <el-table-column label="选科要求" min-width="150">
              <template #default="{ row }">{{ display(row.subjectRequirement, '暂无') }}</template>
            </el-table-column>
            <el-table-column label="录取人数" width="90">
              <template #default="{ row }">{{ display(row.enrollCount) }}</template>
            </el-table-column>
            <el-table-column label="最低分" width="80">
              <template #default="{ row }">{{ display(row.minScore) }}</template>
            </el-table-column>
            <el-table-column label="最低位次" width="100">
              <template #default="{ row }">{{ display(row.minRank) }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getUniversityDetail, getUniversityMajorScores, getUniversityScores } from '../api/data'
import { display } from '../utils/format'

const route = useRoute()
const router = useRouter()
const id = route.params.id

const provinces = ['北京', '天津', '河北', '山西', '内蒙古', '辽宁', '吉林', '黑龙江', '上海', '江苏', '浙江',
  '安徽', '福建', '江西', '山东', '河南', '湖北', '湖南', '广东', '广西', '海南', '重庆', '四川', '贵州',
  '云南', '西藏', '陕西', '甘肃', '青海', '宁夏', '新疆']
const categories = ['物理类', '历史类', '理科', '文科', '综合']
const years = [2025, 2024, 2023, 2022]

const loading = ref(false)
const detail = ref({})
const activeTab = ref('group')
const schoolScores = ref([])
const majorScores = ref([])
const scoreLoading = ref(false)
const scoreQuery = reactive({ province: '广东', category: '物理类', examYear: 2025 })

const disciplineList = computed(() => {
  // 源数据中学科评估字段是“{"name":"0101 哲学","value":"A+"},{"name":...}”这样的
  // 多个 JSON 对象拼接（没有外层方括号），需要补上括号后再解析。
  const raw = detail.value.disciplineEval
  if (!raw) return []
  const s = String(raw).trim()
  if (!s) return []
  try {
    const parsed = JSON.parse(s)
    return Array.isArray(parsed) ? parsed : []
  } catch (e) {
    // fallthrough：尝试按逗号拼接的对象列表解析
  }
  try {
    const arr = JSON.parse('[' + s + ']')
    return Array.isArray(arr) ? arr : []
  } catch (e) {
    return []
  }
})

function tagType(value) {
  if (!value) return 'info'
  if (value.startsWith('A')) return 'danger'
  if (value.startsWith('B')) return 'warning'
  return 'info'
}

async function loadDetail() {
  loading.value = true
  try {
    detail.value = await getUniversityDetail(id)
  } finally {
    loading.value = false
  }
}

async function loadScores() {
  if (!scoreQuery.province) return
  scoreLoading.value = true
  try {
    const params = {
      province: scoreQuery.province,
      category: scoreQuery.category || undefined,
      examYear: scoreQuery.examYear || undefined
    }
    const [groups, majors] = await Promise.all([
      getUniversityScores(id, params),
      getUniversityMajorScores(id, params)
    ])
    schoolScores.value = groups || []
    majorScores.value = majors || []
  } finally {
    scoreLoading.value = false
  }
}

function goMajor(name) {
  router.push({ path: '/majors/detail', query: { name } })
}

function back() {
  router.push('/universities')
}

onMounted(async () => {
  await loadDetail()
  await loadScores()
})
</script>

<style scoped>
.header-card {
  margin-bottom: 16px;
}
.header {
  margin-bottom: 12px;
}
.school-name {
  font-size: 20px;
  font-weight: 600;
  margin: 0 10px 0 8px;
}
.sub {
  color: #909399;
  font-size: 12px;
  margin: 6px 0 0 8px;
}
.desc {
  margin-top: 4px;
}
.block-card {
  margin-bottom: 16px;
  min-height: 232px;
}
.tag-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  max-height: 180px;
  overflow-y: auto;
}
.eval-tag b {
  color: #409eff;
  margin-left: 2px;
}
.major-line {
  color: #606266;
  font-size: 13px;
  line-height: 1.7;
  margin: 0 0 8px;
}
.label {
  color: #909399;
}
.intro {
  max-height: 220px;
  overflow-y: auto;
  color: #606266;
  line-height: 1.8;
  font-size: 13px;
}
.score-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
}
.score-filters {
  display: flex;
  gap: 8px;
}
.score-tip {
  margin-bottom: 12px;
}
</style>
