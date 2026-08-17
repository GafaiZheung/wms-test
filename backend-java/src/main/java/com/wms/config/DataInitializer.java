package com.wms.config;

import com.wms.entity.*;
import com.wms.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 初始化示例数据，方便候选人快速启动开发
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final LocationRepository locationRepository;
    private final InventoryRepository inventoryRepository;

    @Override
    @Transactional
    public void run(String... args) {
        log.info("检查并补齐示例数据...");

        // 商品
        Product p1 = getOrCreateProduct("蓝牙耳机 Pro", "SKU-001", "个");
        Product p2 = getOrCreateProduct("Type-C 数据线", "SKU-002", "条");
        Product p3 = getOrCreateProduct("无线充电板", "SKU-003", "个");
        Product p4 = getOrCreateProduct("手机壳 透明款", "SKU-004", "个");
        getOrCreateProduct("屏幕保护膜", "SKU-005", "张");

        // 仓库
        Warehouse wh1 = getOrCreateWarehouse("WH-A", "广州主仓");
        Warehouse wh2 = getOrCreateWarehouse("WH-B", "深圳保税仓");

        // 库位
        Location loc1 = getOrCreateLocation(wh1.getId(), "WH-A-01-01", "OCCUPIED");
        Location loc2 = getOrCreateLocation(wh1.getId(), "WH-A-01-02", "OCCUPIED");
        getOrCreateLocation(wh1.getId(), "WH-A-02-01", "FREE");
        getOrCreateLocation(wh2.getId(), "WH-B-01-01", "FREE");

        // 库存
        getOrCreateInventory(p1.getId(), loc1.getId(), 150L);
        getOrCreateInventory(p1.getId(), loc2.getId(), 80L);
        getOrCreateInventory(p2.getId(), loc1.getId(), 300L);
        getOrCreateInventory(p3.getId(), loc2.getId(), 5L);
        getOrCreateInventory(p4.getId(), loc1.getId(), 8L);

        log.info("示例数据初始化完成: {} 商品, {} 仓库, {} 库位, {} 库存记录",
                productRepository.count(), warehouseRepository.count(),
                locationRepository.count(), inventoryRepository.count());
    }

    private Product getOrCreateProduct(String name, String sku, String unit) {
        return productRepository.findBySku(sku)
                .orElseGet(() -> productRepository.save(Product.builder()
                        .name(name).sku(sku).unit(unit).build()));
    }

    private Warehouse getOrCreateWarehouse(String code, String name) {
        return warehouseRepository.findByCode(code)
                .orElseGet(() -> warehouseRepository.save(Warehouse.builder()
                        .code(code).name(name).build()));
    }

    private Location getOrCreateLocation(Long warehouseId, String code, String status) {
        return locationRepository.findByCode(code)
                .orElseGet(() -> locationRepository.save(Location.builder()
                        .warehouseId(warehouseId).code(code).status(status).build()));
    }

    private Inventory getOrCreateInventory(Long productId, Long locationId, Long quantity) {
        return inventoryRepository.findByProductIdAndLocationId(productId, locationId)
                .orElseGet(() -> inventoryRepository.save(Inventory.builder()
                        .productId(productId).locationId(locationId).quantity(quantity).build()));
    }
}
