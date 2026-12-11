<template>
  <div>
    <el-card class="filter-card">
      <template #header>
        <div class="card-title">专业查询 <span class="sub">（模块4 · 专业目录聚合检索）</span></div>
      </template>
      <el-form :model="query" inline label-width="70px" @submit.prevent>
        <el-form-item label="关键字">
          <el-input v-model="query.keyword" clearable placeholder="专业名称" style="width: 180px"
                    @keyup.enter="onSearch" />
        </el-form-item>
        <el-form-item label="考生省份">
          <el-select v-model="query.province" clearable placeholder="全国" style="width: 130px"
                     @change="onScopeChange">
            <el-option v-for="o in filters.provinces" :key="o.value" :label="o.value" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="年份">
          <el-select v-model="query.examYear" clearable placeholder="全部" style="width: 110px"
                     @change="onScopeChange">
            <el-option v-for="o in filters.years" :key="o.value" :label="o.value + ' 年'" :value="Number(o.value)" />
          </el-select>
        </el-form-item>
        <el-form-item label="科类">
          <el-select v-model="query.category" clearable placeholder="全部" style="width: 120px">
            <el-option v-for="o in filters.categories" :key="o.value" :label="o.value" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="批次">
          <el-select v-model="query.batch" clearable placeholder="全部" style="width: 120px">
            <el-option v-for="o in filters.batches" :key="o.value" :label="o.value" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="选科要求">
          <el-select v-model="query.subjectRequirement" clearable placeholder="全部" style="width: 190px">
            <el-option v-for="o in filters.subjectRequirements" :key="o.value" :label="o.value" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-select v-model="query.sortBy" style="width: 140px">
            <el-option label="开设院校数" value="schoolCount" />
            <el-option label="招生计划数" value="planTotal" />
            <el-option label="专业名称" value="majorName" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="onSearch">查询</el-button>
          <el-button @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" show-icon class="tip"
                title="招生计划数为当前筛选口径（省份/年份/科类/批次）下的累计值；不选省份时为全国累计。" />
    </el-card>

    <el-card class="table-card">
      <el-table :data="records" v-loading="loading" border stripe>
        <el-table-column label="专业名称" min-width="220">
          <template #default="{ row }">
            <el-link type="primary" @click="goDetail(row)">{{ row.majorName }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="schoolCount" label="开设院校数" width="110" sortable />
        <el-table-column label="招生计划数" width="120" sortable>
          <template #default="{ row }">{{ formatNumber(row.planTotal) }}</template>
        </el-table-column>
        <el-table-column label="平均学费（元/年）" width="150">
          <template #default="{ row }">{{ formatNumber(row.avgTuition) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="goDetail(row)">招生明细</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :total="total"
                       :page-sizes="[10, 20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                       @current-change="load" @size-change="onSizeChange" />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getMajorFilters, getMajorPage } from '../api/data'

const router = useRouter()

const filters = reactive({ provinces: [], years: [], categories: [], batches: [], subjectRequirements: [] })
const query = reactive({
  keyword: '',
  province: '广东',
  examYear: 2025,
  category: '物理类',
  batch: '',
  subjectRequirement: '',
  sortBy: 'schoolCount',
  page: 1,
  size: 20
})
const records = ref([])
const total = ref(0)
const loading = ref(false)

function formatNumber(v) {
  if (v === null || v === undefined || v === '') return '—'
  const n = Number(v)
  return Number.isNaN(n) ? String(v) : n.toLocaleString('zh-CN')
}

async function load() {
  loading.value = true
  try {
    const data = await getMajorPage({
      keyword: query.keyword || undefined,
      province: query.province || undefined,
      examYear: query.examYear || undefined,
      category: query.category || undefined,
      batch: query.batch || undefined,
      subjectRequirement: query.subjectRequirement || undefined,
      sortBy: query.sortBy,
      page: query.page,
      size: query.size
    })
    records.value = data.records || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

async function loadFilters() {
  const data = await getMajorFilters({
    province: query.province || undefined,
    examYear: query.examYear || undefined
  })
  Object.assign(filters, {
    provinces: data.provinces || [],
    years: data.years || [],
    categories: data.categories || [],
    batches: data.batches || [],
    subjectRequirements: data.subjectRequirements || []
  })
  // 切换省份/年份后，若已选批次/选科不在新选项中则清空，避免查空
  if (query.batch && !filters.batches.some((o) => o.value === query.batch)) query.batch = ''
  if (query.subjectRequirement &&
      !filters.subjectRequirements.some((o) => o.value === query.subjectRequirement)) {
    query.subjectRequirement = ''
  }
}

function onScopeChange() {
  loadFilters().catch(() => {})
  query.page = 1
  load()
}

function onSearch() {
  query.page = 1
  load()
}

function onReset() {
  Object.assign(query, {
    keyword: '', province: '广东', examYear: 2025, category: '物理类', batch: '',
    subjectRequirement: '', sortBy: 'schoolCount', page: 1, size: 20
  })
  loadFilters().catch(() => {})
  load()
}

function onSizeChange() {
  query.page = 1
  load()
}

function goDetail(row) {
  router.push({ path: '/majors/detail', query: { name: row.majorName } })
}

onMounted(async () => {
  // 筛选选项与列表并行加载：列表不被筛选器查询阻塞
  await Promise.all([loadFilters().catch(() => {}), load()])
})
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}
.card-title {
  font-size: 16px;
  font-weight: 600;
}
.sub {
  color: #909399;
  font-size: 12px;
  font-weight: normal;
  margin-left: 6px;
}
.tip {
  margin-top: 4px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
