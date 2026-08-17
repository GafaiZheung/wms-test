package com.wms.repository;

import com.wms.entity.Inventory;
import com.wms.repository.projection.InventoryView;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 库存 Repository — 候选人需要实现库存查询（任务2）
 * 提示：你可能需要添加自定义查询方法
 */
@Repository
public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    Optional<Inventory> findByProductIdAndLocationId(Long productId, Long locationId);

    boolean existsByProductId(Long productId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO inventory(product_id, location_id, quantity, created_at, updated_at)
            VALUES (:productId, :locationId, :quantity, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3))
            ON DUPLICATE KEY UPDATE
                quantity = quantity + VALUES(quantity),
                updated_at = CURRENT_TIMESTAMP(3)
            """, nativeQuery = true)
    int addStock(@Param("productId") Long productId,
                 @Param("locationId") Long locationId,
                 @Param("quantity") Long quantity);

    /**
     * 条件原子扣减：更新成功表示库存充足，返回 0 表示库存不存在或不足。
     * MySQL 会对命中的库存行加排他锁，并在并发等待后重新判断 quantity 条件。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE inventory
            SET quantity = quantity - :quantity,
                updated_at = CURRENT_TIMESTAMP(3)
            WHERE product_id = :productId
              AND location_id = :locationId
              AND quantity >= :quantity
            """, nativeQuery = true)
    int deductStock(@Param("productId") Long productId,
                    @Param("locationId") Long locationId,
                    @Param("quantity") Long quantity);

    /**
     * 库存不足后读取最新已提交数量，避免 REPEATABLE READ 的一致性快照返回旧值。
     */
    @Query(value = """
            SELECT quantity
            FROM inventory
            WHERE product_id = :productId
              AND location_id = :locationId
            FOR UPDATE
            """, nativeQuery = true)
    Optional<Long> findCurrentQuantityForUpdate(@Param("productId") Long productId,
                                                @Param("locationId") Long locationId);

    /**
     * 一次 JOIN 返回页面所需数据，避免先查库存再逐行查询关联信息。
     */
    @Query(value = """
            SELECT i.product_id AS productId,
                   p.name AS productName,
                   p.sku AS sku,
                   l.code AS locationCode,
                   w.name AS warehouseName,
                   i.quantity AS quantity,
                   i.updated_at AS updatedAt
            FROM inventory i
            INNER JOIN products p ON p.id = i.product_id
            INNER JOIN locations l ON l.id = i.location_id
            INNER JOIN warehouses w ON w.id = l.warehouse_id
            WHERE (:keyword IS NULL
                   OR p.name LIKE CONCAT('%', :keyword, '%')
                   OR p.sku LIKE CONCAT('%', :keyword, '%'))
              AND (:warehouseId IS NULL OR l.warehouse_id = :warehouseId)
              AND (:locationCode IS NULL OR l.code LIKE CONCAT(:locationCode, '%'))
            ORDER BY i.updated_at DESC, i.id DESC
            """,
            countQuery = """
            SELECT COUNT(*)
            FROM inventory i
            INNER JOIN products p ON p.id = i.product_id
            INNER JOIN locations l ON l.id = i.location_id
            WHERE (:keyword IS NULL
                   OR p.name LIKE CONCAT('%', :keyword, '%')
                   OR p.sku LIKE CONCAT('%', :keyword, '%'))
              AND (:warehouseId IS NULL OR l.warehouse_id = :warehouseId)
              AND (:locationCode IS NULL OR l.code LIKE CONCAT(:locationCode, '%'))
            """,
            nativeQuery = true)
    Page<InventoryView> searchInventory(@Param("keyword") String keyword,
                                        @Param("warehouseId") Long warehouseId,
                                        @Param("locationCode") String locationCode,
                                        Pageable pageable);
}
