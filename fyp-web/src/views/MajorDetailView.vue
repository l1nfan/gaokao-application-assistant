<template>
  <div>
    <el-card class="header-card">
      <div class="header">
        <div>
          <el-button link type="primary" @click="back">← 返回专业列表</el-button>
          <span class="major-name">{{ majorName }}</span>
          <span class="summary">共 {{ total }} 条招生计划</span>
        </div>
        <div class="filters">
          <el-select v-model="query.province" clearable placeholder="考生省份" style="width: 120px">
            <el-option v-for="p in provinces" :key="p" :label="p" :value="p" />
          </el-select>
          <el-select v-model="query.examYear" clearable placeholder="年份（全部）" style="width: 120px">
            <el-option v-for="y in years" :key="y" :label="y + ' 年'" :value="y" />
          </el-select>
          <el-select v-model="query.category" clearable placeholder="科类（全部）" style="width: 130px">
            <el-option v-for="c in categories" :key="c" :label="c" :value="c" />
          </el-select>
          <el-input v-model="query.batch" clearable placeholder="批次（可选）" style="width: 130px"
                    @keyup.enter="onSearch" />
          <el-button type="primary" @click="onSearch">查询</el-button>
        </div>
      </div>
      <el-alert type="info" :closable="false" show-icon
                title="数据说明：招生明细按“院校 × 专业组 × 批次 × 科类 × 招生类型 × 年份 × 考生省份”统计，招生人数为计划数。" />
    </el-card>

    <el-card>
      <el-table :data="records" v-loading="loading" border stripe>
        <el-table-column label="院校名称" min-width="190">
          <template #default="{ row }">
            <el-link type="primary" @click="goUniversity(row.schoolName)">{{ row.schoolName }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="examYear" label="年份" width="70" />
        <el-table-column prop="province" label="考生省份" width="90" />
        <el-table-column prop="batch" label="批次" width="110" />
        <el-table-column prop="enrollType" label="招生类型" width="100" />
        <el-table-column prop="majorGroup" label="专业组" width="90" />
        <el-table-column prop="majorCode" label="专业代码" width="90" />
        <el-table-column prop="subjectRequirement" label="选科要求" min-width="160" />
        <el-table-column prop="planCount" label="招生人数" width="90" />
        <el-table-column prop="durationYears" label="学制" width="70" />
        <el-table-column label="学费（元/年）" width="110">
          <template #default="{ row }">{{ row.tuition ?? '—' }}</template>
        </el-table-column>
        <el-table-column prop="category" label="科类" width="80" />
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
import { useRoute, useRouter } from 'vue-router'
import { getMajorPlans } from '../api/data'

const route = useRoute()
const router = useRouter()
const majorName = String(route.query.name || '')

const provinces = ['北京', '天津', '河北', '山西', '内蒙古', '辽宁', '吉林', '黑龙江', '上海', '江苏', '浙江',
  '安徽', '福建', '江西', '山东', '河南', '湖北', '湖南', '广东', '广西', '海南', '重庆', '四川', '贵州',
  '云南', '西藏', '陕西', '甘肃', '青海', '宁夏', '新疆']
const categories = ['物理类', '历史类', '理科', '文科', '综合']
const years = [2025, 2024, 2023, 2022]

const query = reactive({ province: '广东', examYear: 2025, category: '物理类', batch: '', page: 1, size: 20 })
const records = ref([])
const total = ref(0)
const loading = ref(false)

async function load() {
  if (!majorName) return
  loading.value = true
  try {
    const data = await getMajorPlans({
      majorName,
      province: query.province || undefined,
      examYear: query.examYear || undefined,
      category: query.category || undefined,
      batch: query.batch || undefined,
      page: query.page,
      size: query.size
    })
    records.value = data.records || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.page = 1
  load()
}

function onSizeChange() {
  query.page = 1
  load()
}

function goUniversity(name) {
  router.push({ path: '/universities', query: { keyword: name } })
}

function back() {
  router.push({ path: '/majors' })
}

onMounted(() => {
  if (!majorName) {
    router.replace('/majors')
    return
  }
  load()
})
</script>

<style scoped>
.header-card {
  margin-bottom: 16px;
}
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
.major-name {
  font-size: 20px;
  font-weight: 600;
  margin: 0 10px 0 8px;
}
.summary {
  color: #909399;
  font-size: 13px;
}
.filters {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
