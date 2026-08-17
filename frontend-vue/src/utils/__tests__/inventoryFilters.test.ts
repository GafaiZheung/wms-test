import { describe, expect, it } from 'vitest'
import { buildInventoryQuery, hasInventoryFilters } from '../inventoryFilters'

describe('buildInventoryQuery', () => {
  it('去除文本两端空格，并原样保留仓库与分页条件', () => {
    expect(buildInventoryQuery({
      keyword: '  SKU-001  ',
      warehouseId: 2,
      locationCode: '  WH-A-01  ',
      page: 3,
      pageSize: 50,
    })).toEqual({
      keyword: 'SKU-001',
      warehouseId: 2,
      locationCode: 'WH-A-01',
      page: 3,
      pageSize: 50,
    })
  })

  it('空白文本转换为 undefined，避免后端执行无效模糊查询', () => {
    expect(buildInventoryQuery({
      keyword: '   ',
      warehouseId: undefined,
      locationCode: '',
      page: 1,
      pageSize: 20,
    })).toEqual({
      keyword: undefined,
      warehouseId: undefined,
      locationCode: undefined,
      page: 1,
      pageSize: 20,
    })
  })

  it('保留商品名称中间的空格', () => {
    expect(buildInventoryQuery({
      keyword: ' 蓝牙耳机 Pro ',
      warehouseId: undefined,
      locationCode: '',
      page: 1,
      pageSize: 20,
    }).keyword).toBe('蓝牙耳机 Pro')
  })
})

describe('hasInventoryFilters', () => {
  it('条件为空或只有空白时返回 false，重置按钮无需重新查询', () => {
    expect(hasInventoryFilters({ keyword: '  ', warehouseId: undefined, locationCode: ' ' }))
      .toBe(false)
  })

  it('仅填写关键词时返回 true', () => {
    expect(hasInventoryFilters({ keyword: 'SKU-001', warehouseId: undefined, locationCode: '' }))
      .toBe(true)
  })

  it('仅选择仓库时返回 true', () => {
    expect(hasInventoryFilters({ keyword: '', warehouseId: 1, locationCode: '' }))
      .toBe(true)
  })

  it('仅填写库位时返回 true', () => {
    expect(hasInventoryFilters({ keyword: '', warehouseId: undefined, locationCode: 'WH-A-01' }))
      .toBe(true)
  })
})
