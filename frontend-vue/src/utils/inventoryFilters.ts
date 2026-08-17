export interface InventoryFilterState {
  keyword: string
  warehouseId?: number
  locationCode: string
  page: number
  pageSize: number
}

export interface InventoryQueryParams {
  keyword?: string
  warehouseId?: number
  locationCode?: string
  page: number
  pageSize: number
}

/**
 * 将页面筛选状态转换为接口参数，空白文本不发送给后端。
 */
export const buildInventoryQuery = (filters: InventoryFilterState): InventoryQueryParams => ({
  keyword: filters.keyword.trim() || undefined,
  warehouseId: filters.warehouseId,
  locationCode: filters.locationCode.trim() || undefined,
  page: filters.page,
  pageSize: filters.pageSize,
})

export const hasInventoryFilters = (
  filters: Pick<InventoryFilterState, 'keyword' | 'warehouseId' | 'locationCode'>,
) => Boolean(filters.keyword.trim() || filters.warehouseId || filters.locationCode.trim())
