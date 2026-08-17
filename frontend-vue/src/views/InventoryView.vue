<script setup lang="ts">
/**
 * ============================================
 *  库存查询页 — 候选人需要实现（任务2）
 * ============================================
 *
 * 需求：
 * 1. 搜索栏：商品名称/SKU 模糊搜索 + 仓库下拉筛选
 * 2. 表格展示：商品名称、SKU、库位编码、仓库名、库存数量、更新时间
 * 3. 库存数量 < 10 的行高亮为红色
 * 4. 支持分页
 *
 * 建议使用 AI 协作完成此页面，参考 ProductsView.vue 的实现风格
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getInventory,
  getWarehouses,
  type InventoryItem,
  type Warehouse,
} from '@/api'
import { buildInventoryQuery, hasInventoryFilters } from '@/utils/inventoryFilters'

const keyword = ref('')
const warehouseId = ref<number | undefined>()
const locationCode = ref('')
const warehouses = ref<Warehouse[]>([])
const loading = ref(false)
const inventoryList = ref<InventoryItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
let debounceTimer: ReturnType<typeof setTimeout> | undefined
let latestRequestId = 0

const loadInventory = async () => {
  const requestId = ++latestRequestId
  loading.value = true
  try {
    const res = await getInventory(buildInventoryQuery({
      keyword: keyword.value,
      warehouseId: warehouseId.value,
      locationCode: locationCode.value,
      page: page.value,
      pageSize: pageSize.value,
    }))
    if (requestId === latestRequestId) {
      inventoryList.value = res.data.list
      total.value = res.data.total
    }
  } catch (error: any) {
    if (requestId === latestRequestId) {
      ElMessage.error('库存加载失败: ' + (error.response?.data?.message || error.message))
    }
  } finally {
    if (requestId === latestRequestId) loading.value = false
  }
}

const loadWarehouses = async () => {
  try {
    const res = await getWarehouses()
    warehouses.value = res.data
  } catch (error: any) {
    ElMessage.error('仓库加载失败: ' + (error.response?.data?.message || error.message))
  }
}

const queryNow = () => {
  if (debounceTimer) clearTimeout(debounceTimer)
  page.value = 1
  loadInventory()
}

const resetFilters = () => {
  const hasFilters = hasInventoryFilters({
    keyword: keyword.value,
    warehouseId: warehouseId.value,
    locationCode: locationCode.value,
  })
  keyword.value = ''
  warehouseId.value = undefined
  locationCode.value = ''
  page.value = 1
  if (!hasFilters) loadInventory()
}

const handlePageChange = (newPage: number) => {
  page.value = newPage
  loadInventory()
}

const handleSizeChange = (newSize: number) => {
  pageSize.value = newSize
  page.value = 1
  loadInventory()
}

const getRowClassName = ({ row }: { row: InventoryItem }) =>
  row.quantity < 10 ? 'low-stock-row' : ''

const formatDateTime = (value: string) =>
  value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '-'

watch([keyword, warehouseId, locationCode], () => {
  if (debounceTimer) clearTimeout(debounceTimer)
  debounceTimer = setTimeout(() => {
    page.value = 1
    loadInventory()
  }, 300)
})

onMounted(() => {
  loadWarehouses()
  loadInventory()
})

onBeforeUnmount(() => {
  if (debounceTimer) clearTimeout(debounceTimer)
})
</script>

<template>
  <div>
    <h3>库存查询</h3>

    <!-- 搜索栏 — 候选人实现 -->
    <div style="display: flex; gap: 12px; margin-bottom: 16px">
      <el-input
        v-model="keyword"
        placeholder="搜索商品名称/SKU..."
        style="width: 300px"
        clearable
        @keyup.enter="queryNow"
      />
      <el-select v-model="warehouseId" placeholder="全部仓库" clearable style="width: 200px">
        <el-option
          v-for="warehouse in warehouses"
          :key="warehouse.id"
          :label="warehouse.name"
          :value="warehouse.id"
        />
      </el-select>
      <el-input
        v-model="locationCode"
        placeholder="库位编码..."
        style="width: 200px"
        clearable
        @keyup.enter="queryNow"
      />
      <el-button type="primary" @click="queryNow">查询</el-button>
      <el-button @click="resetFilters">重置</el-button>
    </div>

    <!-- 表格 — 候选人实现 -->
    <el-table
      :data="inventoryList"
      v-loading="loading"
      border
      stripe
      empty-text="暂无库存数据"
      :row-class-name="getRowClassName"
    >
      <el-table-column prop="productName" label="商品名称" />
      <el-table-column prop="sku" label="SKU" width="150" />
      <el-table-column prop="locationCode" label="库位编码" width="150" />
      <el-table-column prop="warehouseName" label="仓库" width="120" />
      <el-table-column prop="quantity" label="库存数量" width="120">
        <template #default="{ row }">
          <el-tag v-if="row.quantity < 10" type="danger">{{ row.quantity }}（偏低）</el-tag>
          <span v-else>{{ row.quantity }}</span>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" width="190">
        <template #default="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      </el-table-column>
    </el-table>

    <!-- 分页 — 候选人实现 -->
    <div style="margin-top: 16px; text-align: right">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[10, 20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </div>
  </div>
</template>

<style scoped>
:deep(.el-table .low-stock-row td.el-table__cell) {
  background-color: #fef0f0 !important;
  color: #c45656;
}
</style>
