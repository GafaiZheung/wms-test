package com.wms.repository.projection;

import java.time.LocalDateTime;

/**
 * 库存列表的只读查询投影，字段名与 SQL 别名保持一致。
 */
public interface InventoryView {

    Long getProductId();

    String getProductName();

    String getSku();

    String getLocationCode();

    String getWarehouseName();

    Long getQuantity();

    LocalDateTime getUpdatedAt();
}
