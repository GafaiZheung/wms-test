<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createOutboundOrder,
  getLocations,
  getProducts,
  getWarehouses,
  type Location,
  type Product,
  type Warehouse,
} from '@/api'

interface OutboundFormItem {
  key: number
  productId?: number
  warehouseId?: number
  quantity: number
  locationCode: string
  locations: Location[]
  loadingLocations: boolean
}

const customerName = ref('')
const items = ref<OutboundFormItem[]>([])
const products = ref<Product[]>([])
const warehouses = ref<Warehouse[]>([])
const loadingOptions = ref(false)
const submitting = ref(false)
let nextItemKey = 1

const loadOptions = async () => {
  loadingOptions.value = true
  try {
    const [productResponse, warehouseResponse] = await Promise.all([
      getProducts(),
      getWarehouses(),
    ])
    products.value = productResponse.data
    warehouses.value = warehouseResponse.data
  } catch (error: any) {
    ElMessage.error(error.response?.data?.message || '商品或仓库数据加载失败')
  } finally {
    loadingOptions.value = false
  }
}

const addItem = () => {
  if (items.value.length >= 100) {
    ElMessage.warning('单次出库明细不能超过 100 行')
    return
  }
  items.value.push({
    key: nextItemKey++,
    productId: undefined,
    warehouseId: undefined,
    quantity: 1,
    locationCode: '',
    locations: [],
    loadingLocations: false,
  })
}

const removeItem = (index: number) => {
  items.value.splice(index, 1)
}

const handleWarehouseChange = async (item: OutboundFormItem, warehouseId?: number) => {
  item.locationCode = ''
  item.locations = []
  if (!warehouseId) return

  item.loadingLocations = true
  try {
    const response = await getLocations(warehouseId)
    if (item.warehouseId === warehouseId) {
      item.locations = response.data.filter((location) => location.status !== 'DISABLED')
    }
  } catch (error: any) {
    ElMessage.error(error.response?.data?.message || '库位加载失败')
  } finally {
    item.loadingLocations = false
  }
}

const validateForm = () => {
  const customer = customerName.value.trim()
  if (!customer) {
    ElMessage.warning('请输入客户名称')
    return false
  }
  if (items.value.length === 0) {
    ElMessage.warning('请至少添加一条出库明细')
    return false
  }

  const invalidIndex = items.value.findIndex(
    (item) => !item.productId || !item.warehouseId || !item.locationCode || item.quantity < 1,
  )
  if (invalidIndex >= 0) {
    ElMessage.warning(`请完整填写第 ${invalidIndex + 1} 行明细`)
    return false
  }

  const itemKeys = new Set<string>()
  const duplicateIndex = items.value.findIndex((item) => {
    const key = `${item.productId}-${item.locationCode}`
    if (itemKeys.has(key)) return true
    itemKeys.add(key)
    return false
  })
  if (duplicateIndex >= 0) {
    ElMessage.warning(`第 ${duplicateIndex + 1} 行商品和库位重复，请合并数量`)
    return false
  }
  return true
}

const resetForm = () => {
  customerName.value = ''
  items.value = []
  addItem()
}

const handleSubmit = async () => {
  if (!validateForm()) return

  try {
    await ElMessageBox.confirm(
      `确认提交 ${items.value.length} 行出库明细吗？提交成功后将立即扣减库存。`,
      '确认出库',
      {
        type: 'warning',
        confirmButtonText: '确认出库',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }

  submitting.value = true
  try {
    const response = await createOutboundOrder({
      customerName: customerName.value.trim(),
      items: items.value.map((item) => ({
        productId: item.productId!,
        quantity: item.quantity,
        locationCode: item.locationCode,
      })),
    })
    ElMessage.success(`出库单 ${response.data.orderNo} 创建成功`)
    resetForm()
  } catch (error: any) {
    ElMessage.error(error.response?.data?.message || '出库单创建失败')
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  await loadOptions()
  addItem()
})
</script>

<template>
  <div class="outbound-page">
    <div class="page-header">
      <div>
        <h2>创建出库单</h2>
        <p>选择商品和来源库位，提交成功后库存将同步扣减。</p>
      </div>
    </div>

    <el-card v-loading="loadingOptions" shadow="never">
      <el-form label-width="100px">
        <el-form-item label="客户名称" required>
          <el-input
            v-model="customerName"
            placeholder="请输入客户名称"
            maxlength="200"
            show-word-limit
            clearable
          />
        </el-form-item>

        <el-form-item label="出库明细" required>
          <el-button type="primary" plain :disabled="items.length >= 100" @click="addItem">
            + 添加明细
          </el-button>
          <span class="item-count">共 {{ items.length }} 行</span>
        </el-form-item>
      </el-form>

      <el-table :data="items" row-key="key" border empty-text="请添加出库明细">
        <el-table-column type="index" label="#" width="55" align="center" />

        <el-table-column label="商品" min-width="240">
          <template #default="{ row }">
            <el-select
              v-model="row.productId"
              filterable
              placeholder="按名称或 SKU 搜索"
              style="width: 100%"
            >
              <el-option
                v-for="product in products"
                :key="product.id"
                :label="`${product.name}（${product.sku}）`"
                :value="product.id"
              />
            </el-select>
          </template>
        </el-table-column>

        <el-table-column label="来源仓库" min-width="180">
          <template #default="{ row }">
            <el-select
              v-model="row.warehouseId"
              placeholder="选择仓库"
              style="width: 100%"
              @change="handleWarehouseChange(row, $event)"
            >
              <el-option
                v-for="warehouse in warehouses"
                :key="warehouse.id"
                :label="warehouse.name"
                :value="warehouse.id"
              />
            </el-select>
          </template>
        </el-table-column>

        <el-table-column label="来源库位" min-width="190">
          <template #default="{ row }">
            <el-select
              v-model="row.locationCode"
              :loading="row.loadingLocations"
              :disabled="!row.warehouseId"
              placeholder="选择库位"
              style="width: 100%"
            >
              <el-option
                v-for="location in row.locations"
                :key="location.id"
                :label="location.code"
                :value="location.code"
              />
            </el-select>
          </template>
        </el-table-column>

        <el-table-column label="出库数量" width="180">
          <template #default="{ row }">
            <el-input-number
              v-model="row.quantity"
              :min="1"
              :max="999999999"
              :precision="0"
              controls-position="right"
              style="width: 100%"
            />
          </template>
        </el-table-column>

        <el-table-column label="操作" width="90" align="center">
          <template #default="{ $index }">
            <el-button type="danger" link @click="removeItem($index)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="actions">
        <el-button :disabled="items.length >= 100" @click="addItem">继续添加</el-button>
        <el-button
          type="danger"
          :loading="submitting"
          :disabled="items.length === 0 || loadingOptions"
          @click="handleSubmit"
        >
          提交出库单
        </el-button>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.outbound-page {
  max-width: 1200px;
  margin: 0 auto;
}

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.page-header h2 {
  margin: 0 0 6px;
  color: #303133;
}

.page-header p {
  margin: 0;
  color: #909399;
}

.item-count {
  margin-left: 12px;
  color: #909399;
  font-size: 13px;
}

.actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 20px;
}
</style>
