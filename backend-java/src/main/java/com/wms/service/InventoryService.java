package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.dto.InboundOrderCreateRequest;
import com.wms.dto.InboundOrderResponse;
import com.wms.dto.InventoryResponse;
import com.wms.entity.InboundOrder;
import com.wms.entity.InboundOrderItem;
import com.wms.entity.Inventory;
import com.wms.entity.Location;
import com.wms.entity.Product;
import com.wms.entity.StockMovement;
import com.wms.repository.InboundOrderItemRepository;
import com.wms.repository.InboundOrderRepository;
import com.wms.repository.InventoryRepository;
import com.wms.repository.LocationRepository;
import com.wms.repository.OrderSequenceRepository;
import com.wms.repository.ProductRepository;
import com.wms.repository.StockMovementRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * ============================================
 *  候选人需要实现以下两个方法：
 * ============================================
 *
 * 1. createInboundOrder() — 入库单创建（任务1）
 *    要求：
 *    - 生成入库单号（格式 IN-YYYYMMDD-XXX）
 *    - 校验商品和库位是否存在
 *    - 在事务中同时创建入库单和更新库存
 *    - 参数校验已在 DTO 层通过 @Valid 处理
 *
 * 2. queryInventory() — 库存查询（任务2）
 *    要求：
 *    - 支持按商品名称/SKU模糊搜索
 *    - 支持按仓库筛选
 *    - 支持分页
 *    - 返回关联的商品名称和仓库名称
 *    - 注意性能：使用 JOIN 查询而非 N+1
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private static final DateTimeFormatter ORDER_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final InventoryRepository inventoryRepository;
    private final InboundOrderRepository inboundOrderRepository;
    private final InboundOrderItemRepository inboundOrderItemRepository;
    private final ProductRepository productRepository;
    private final LocationRepository locationRepository;
    private final OrderSequenceRepository orderSequenceRepository;
    private final StockMovementRepository stockMovementRepository;

    /**
     * 入库单创建 — 候选人实现
     */
    @Transactional
    public InboundOrderResponse createInboundOrder(InboundOrderCreateRequest request) {
        String supplierName = request.getSupplierName().trim();
        List<ResolvedInboundItem> resolvedItems = resolveAndValidateItems(request.getItems());
        String orderNo = nextInboundOrderNo();

        InboundOrder order = inboundOrderRepository.save(InboundOrder.builder()
                .orderNo(orderNo)
                .supplierName(supplierName)
                .status("COMPLETED")
                .build());

        List<InboundOrderResponse.Item> responseItems = new ArrayList<>(resolvedItems.size());
        int lineNo = 1;
        for (ResolvedInboundItem resolved : resolvedItems) {
            Product product = resolved.product();
            Location location = resolved.location();
            long quantity = resolved.quantity();

            inboundOrderItemRepository.save(InboundOrderItem.builder()
                    .orderId(order.getId())
                    .lineNo(lineNo++)
                    .productId(product.getId())
                    .locationId(location.getId())
                    .quantity(quantity)
                    .productSku(product.getSku())
                    .productName(product.getName())
                    .locationCode(location.getCode())
                    .build());

            inventoryRepository.addStock(product.getId(), location.getId(), quantity);
            Inventory inventory = inventoryRepository
                    .findByProductIdAndLocationId(product.getId(), location.getId())
                    .orElseThrow(() -> new IllegalStateException("库存累加后未找到库存记录"));

            long quantityAfter = inventory.getQuantity();
            stockMovementRepository.save(StockMovement.builder()
                    .movementType("INBOUND")
                    .productId(product.getId())
                    .locationId(location.getId())
                    .quantityChange(quantity)
                    .quantityBefore(quantityAfter - quantity)
                    .quantityAfter(quantityAfter)
                    .sourceType("INBOUND_ORDER")
                    .sourceId(order.getId())
                    .sourceOrderNo(orderNo)
                    .build());

            if ("FREE".equals(location.getStatus())) {
                location.setStatus("OCCUPIED");
                locationRepository.save(location);
            }

            responseItems.add(InboundOrderResponse.Item.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .sku(product.getSku())
                    .quantity(quantity)
                    .locationCode(location.getCode())
                    .build());
        }

        log.info("创建入库单成功: orderNo={}, supplier={}, itemCount={}",
                orderNo, supplierName, resolvedItems.size());
        return InboundOrderResponse.builder()
                .id(order.getId())
                .orderNo(orderNo)
                .supplierName(supplierName)
                .status(order.getStatus())
                .items(responseItems)
                .createdAt(order.getCreatedAt())
                .build();
    }

    private List<ResolvedInboundItem> resolveAndValidateItems(
            List<InboundOrderCreateRequest.InboundItemRequest> items) {
        List<ResolvedInboundItem> resolvedItems = new ArrayList<>(items.size());
        for (int index = 0; index < items.size(); index++) {
            InboundOrderCreateRequest.InboundItemRequest item = items.get(index);
            int lineNo = index + 1;
            Product product = productRepository.findById(item.getProductId())
                    .orElseThrow(() -> new BusinessException(404,
                            "第" + lineNo + "行商品不存在: " + item.getProductId()));

            String locationCode = item.getLocationCode().trim();
            Location location = locationRepository.findByCode(locationCode)
                    .orElseThrow(() -> new BusinessException(404,
                            "第" + lineNo + "行库位不存在: " + locationCode));
            if ("DISABLED".equals(location.getStatus())) {
                throw new BusinessException("第" + lineNo + "行库位已停用: " + locationCode);
            }
            resolvedItems.add(new ResolvedInboundItem(product, location, item.getQuantity()));
        }
        return resolvedItems;
    }

    private String nextInboundOrderNo() {
        LocalDate today = LocalDate.now();
        try {
            orderSequenceRepository.increment("IN", today);
        } catch (DataIntegrityViolationException exception) {
            throw new BusinessException("今日入库单数量已达到999张上限");
        }
        long sequence = orderSequenceRepository.currentConnectionSequence();
        if (sequence < 1 || sequence > 999) {
            throw new BusinessException("今日入库单数量已达到999张上限");
        }
        return "IN-" + today.format(ORDER_DATE_FORMAT) + "-" + String.format("%03d", sequence);
    }

    private record ResolvedInboundItem(Product product, Location location, long quantity) {
    }

    /**
     * 库存查询 — 候选人实现
     */
    public List<InventoryResponse> queryInventory(String keyword, Long warehouseId,
                                                   int page, int pageSize) {
        // TODO: 候选人实现
        throw new UnsupportedOperationException("请实现库存查询功能（任务2）");
    }
}
