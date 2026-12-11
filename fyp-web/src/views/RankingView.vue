<template>
  <div>
    <el-card class="filter-card">
      <template #header>
        <div class="card-title">一分一段查询 <span class="sub">（模块5 · 分数↔位次双向换算基础数据）</span></div>
      </template>
      <el-form :model="query" inline label-width="70px" @submit.prevent>
        <el-form-item label="考生省份">
          <el-select v-model="query.province" placeholder="请选择" style="width: 120px" @change="onScopeChange">
            <el-option v-for="o in options.provinces" :key="o.value" :label="o.value" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="年份">
          <el-select v-model="query.examYear" placeholder="请选择" style="width: 110px" @change="onScopeChange">
            <el-option v-for="o in options.years" :key="o.value" :label="o.value + ' 年'" :value="Number(o.value)" />
          </el-select>
        </el-form-item>
        <el-form-item label="科类">
          <el-select v-model="query.category" placeholder="请选择" style="width: 120px" @change="onScopeChange">
            <el-option v-for="o in options.categories" :key="o.value" :label="o.value" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="refreshAll">查询</el-button>
        </el-form-item>
      </el-form>
      <div class="control-lines" v-if="controlLines.length">
        <span class="cl-label">批次控制线：</span>
        <el-tag v-for="c in controlLines" :key="c.batch" type="warning" effect="plain" class="cl-tag">
          {{ controlLineLabel(c) }}
        </el-tag>
      </div>
    </el-card>

    <el-row :gutter="16">
      <el-col :span="12">
        <el-card class="convert-card">
          <template #header>分数查位次</template>
          <div class="convert-row">
            <el-input-number v-model="scoreQuery.score" :min="0" :max="750" :controls="false"
                             placeholder="输入分数" style="width: 130px" />
            <span class="unit">分</span>
            <el-button type="primary" :loading="scoreQuery.loading" @click="doScoreToRank">查询位次</el-button>
          </div>
          <el-descriptions v-if="scoreQuery.result" :column="2" border class="result">
            <el-descriptions-item label="分数段">{{ display(scoreQuery.result.score) }}</el-descriptions-item>
            <el-descriptions-item label="位次区间">{{ display(scoreQuery.result.rankRange) }}</el-descriptions-item>
            <el-descriptions-item label="最低位次">{{ display(scoreQuery.result.cumulativeCount) }}</el-descriptions-item>
            <el-descriptions-item label="本段人数">{{ display(scoreQuery.result.segmentCount) }}</el-descriptions-item>
            <el-descriptions-item label="批次">{{ display(scoreQuery.result.batch, '暂无') }}</el-descriptions-item>
            <el-descriptions-item label="批次线">{{ display(scoreQuery.result.controlLine) }}</el-descriptions-item>
          </el-descriptions>
          <el-empty v-else description="输入分数后查询全省位次" :image-size="50" />
        </el-card>
      </el-col>
      <el-col :span="12">
        <el-card class="convert-card">
          <template #header>位次查分数</template>
          <div class="convert-row">
            <el-input-number v-model="rankQuery.rank" :min="1" :controls="false"
                             placeholder="输入位次" style="width: 140px" />
            <span class="unit">名</span>
            <el-button type="primary" :loading="rankQuery.loading" @click="doRankToScore">查询分数</el-button>
          </div>
          <el-descriptions v-if="rankQuery.result" :column="2" border class="result">
            <el-descriptions-item label="对应分数段">{{ display(rankQuery.result.score) }}</el-descriptions-item>
            <el-descriptions-item label="位次区间">{{ display(rankQuery.result.rankRange) }}</el-descriptions-item>
            <el-descriptions-item label="本段人数">{{ display(rankQuery.result.segmentCount) }}</el-descriptions-item>
            <el-descriptions-item label="累计人数">{{ display(rankQuery.result.cumulativeCount) }}</el-descriptions-item>
            <el-descriptions-item label="批次">{{ display(rankQuery.result.batch, '暂无') }}</el-descriptions-item>
            <el-descriptions-item label="批次线">{{ display(rankQuery.result.controlLine) }}</el-descriptions-item>
          </el-descriptions>
          <el-empty v-else description="输入位次后查询对应分数段" :image-size="50" />
        </el-card>
      </el-col>
    </el-row>

    <el-card>
      <template #header>
        <div class="table-header">
          <span>一分一段表</span>
          <el-tag size="small" type="info" effect="plain">共 {{ total }} 个分数段</el-tag>
        </div>
      </template>
      <el-table :data="records" v-loading="loading" border stripe max-height="620">
        <el-table-column label="分数段" width="110">
          <template #default="{ row }">{{ display(row.score) }}</template>
        </el-table-column>
        <el-table-column label="位次区间" width="130">
          <template #default="{ row }">{{ display(row.rankRange) }}</template>
        </el-table-column>
        <el-table-column label="本段人数" width="100">
          <template #default="{ row }">{{ display(row.segmentCount) }}</template>
        </el-table-column>
        <el-table-column label="累计人数（最低位次）" width="170">
          <template #default="{ row }">{{ display(row.cumulativeCount) }}</template>
        </el-table-column>
        <el-table-column label="批次" width="110">
          <template #default="{ row }">{{ display(row.batch, '暂无') }}</template>
        </el-table-column>
        <el-table-column label="批次线" width="90">
          <template #default="{ row }">{{ display(row.controlLine) }}</template>
        </el-table-column>
        <el-table-column label="历史同位次考生得分" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">{{ display(row.historicalScore, '暂无') }}</template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination v-model:current-page="page" v-model:page-size="size" :total="total"
                       :page-sizes="[20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                       @current-change="loadTable" @size-change="onSizeChange" />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getControlLines, getRankingPage, getRankingOptions, getRankToScore, getScoreToRank
} from '../api/data'
import { display } from '../utils/format'

const options = reactive({ provinces: [], years: [], categories: [], batches: [] })
const query = reactive({ province: '广东', examYear: 2025, category: '物理类' })
const controlLines = ref([])

const page = ref(1)
const size = ref(20)
const total = ref(0)
const records = ref([])
const loading = ref(false)

const scoreQuery = reactive({ score: 600, result: null, loading: false })
const rankQuery = reactive({ rank: 10000, result: null, loading: false })

async function loadOptions() {
  const data = await getRankingOptions({
    province: query.province || undefined,
    examYear: query.examYear || undefined
  })
  Object.assign(options, {
    provinces: data.provinces || [],
    years: data.years || [],
    categories: data.categories || [],
    batches: data.batches || []
  })
  if (query.category && !options.categories.some((o) => o.value === query.category)) {
    query.category = options.categories[0]?.value || ''
  }
}

async function loadControlLines() {
  try {
    const data = await getControlLines({ ...query })
    controlLines.value = data || []
  } catch (e) {
    controlLines.value = []
  }
}

async function loadTable() {
  if (!query.province || !query.examYear || !query.category) return
  loading.value = true
  try {
    const data = await getRankingPage({ ...query, page: page.value, size: size.value })
    records.value = data.records || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

/** 批次控制线标签：控制线缺失时显示“未公布”，避免出现只有“分”字的空白。 */
function controlLineLabel(item) {
  const batch = display(item.batch, '该批次')
  const line = display(item.controlLine, '')
  return line === '' ? `${batch} 未公布` : `${batch} ${line} 分`
}

async function refreshAll() {
  page.value = 1
  await Promise.all([loadOptions(), loadControlLines(), loadTable()])
}

function onScopeChange() {
  refreshAll()
}

function onSizeChange() {
  page.value = 1
  loadTable()
}

async function doScoreToRank() {
  if (scoreQuery.score === null || scoreQuery.score === undefined) {
    ElMessage.warning('请输入分数')
    return
  }
  scoreQuery.loading = true
  try {
    scoreQuery.result = await getScoreToRank({ ...query, score: scoreQuery.score })
  } catch (e) {
    scoreQuery.result = null
  } finally {
    scoreQuery.loading = false
  }
}

async function doRankToScore() {
  if (!rankQuery.rank || rankQuery.rank < 1) {
    ElMessage.warning('请输入位次')
    return
  }
  rankQuery.loading = true
  try {
    rankQuery.result = await getRankToScore({ ...query, rank: rankQuery.rank })
  } catch (e) {
    rankQuery.result = null
  } finally {
    rankQuery.loading = false
  }
}

onMounted(async () => {
  await loadOptions()
  await Promise.all([loadControlLines(), loadTable()])
  // 默认带出示例换算结果，便于直接查看
  await Promise.all([doScoreToRank(), doRankToScore()])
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
.control-lines {
  margin-top: 4px;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.cl-label {
  color: #606266;
  font-size: 13px;
}
.cl-tag {
  margin-right: 4px;
}
.convert-card {
  margin-bottom: 16px;
  min-height: 250px;
}
.convert-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.unit {
  color: #909399;
  font-size: 13px;
}
.result {
  margin-top: 8px;
}
.table-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
