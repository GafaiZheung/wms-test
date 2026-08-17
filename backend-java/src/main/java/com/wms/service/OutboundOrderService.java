package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import com.wms.entity.Inventory;
import com.wms.entity.Location;
import com.wms.entity.OutboundOrder;
import com.wms.entity.OutboundOrderItem;
import com.wms.entity.Product;
import com.wms.entity.StockMovement;
import com.wms.repository.InventoryRepository;
import com.wms.repository.LocationRepository;
import com.wms.repository.OutboundOrderItemRepository;
import com.wms.repository.OutboundOrderRepository;
import com.wms.repository.ProductRepository;
import com.wms.repository.StockMovementRepository;
import com.wms.util.OrderNumberGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboundOrderService {

    private final OutboundOrderRepository outboundOrderRepository;
    private final OutboundOrderItemRepository outboundOrderItemRepository;
    private final ProductRepository productRepository;
    private final LocationRepository locationRepository;
    private final InventoryRepository inventoryRepository;
    private final StockMovementRepository stockMovementRepository;
    private final OrderNumberGenerator orderNumberGenerator;

    /**
     * 单头、全部明细、库存和流水共用一个事务；任意一行失败都会回滚整张出库单。
     * 分布式锁由外层 OutboundOrderLockService 持有，直到本方法完成提交或回滚。
     */
    @Transactional
    public OutboundOrderResponse createOutboundOrder(OutboundOrderCreateRequest request) {
        // 先解析全部主数据，避免处理到中间行才发现商品或库位不存在。
        List<ResolvedOutboundItem> resolvedItems = resolveAndValidateItems(request.getItems());
        String orderNo = orderNumberGenerator.nextOutboundOrderNo();

        OutboundOrder order = outboundOrderRepository.save(OutboundOrder.builder()
                .orderNo(orderNo)
                .customerName(request.getCustomerName().trim())
                .status("COMPLETED")
                .build());

        List<OutboundOrderResponse.Item> responseItems = new ArrayList<>(resolvedItems.size());
        int lineNo = 1;
        for (ResolvedOutboundItem resolved : resolvedItems) {
            Product product = resolved.product();
            Location location = resolved.location();
            long quantity = resolved.quantity();

            // 不使用先查库存再扣减：条件 UPDATE 将库存校验和扣减合并为一个原子动作。
            int affectedRows = inventoryRepository.deductStock(
                    product.getId(), location.getId(), quantity);
            if (affectedRows == 0) {
                // 条件更新失败后使用锁定读，避免 REPEATABLE READ 返回事务开始时的旧库存。
                long available = inventoryRepository
                        .findCurrentQuantityForUpdate(product.getId(), location.getId())
                        .orElse(0L);
                throw new BusinessException(409, "第" + lineNo + "行库存不足: "
                        + product.getSku() + " / " + location.getCode()
                        + "，需要" + quantity + "，可用" + available);
            }

            // deductStock 会清理持久化上下文，此处重新读取的是本次扣减后的数据库值。
            Inventory inventory = inventoryRepository
                    .findByProductIdAndLocationId(product.getId(), location.getId())
                    .orElseThrow(() -> new IllegalStateException("库存扣减后未找到库存记录"));
            long quantityAfter = inventory.getQuantity();

            outboundOrderItemRepository.save(OutboundOrderItem.builder()
                    .orderId(order.getId())
                    .lineNo(lineNo++)
                    .productId(product.getId())
                    .locationId(location.getId())
                    .quantity(quantity)
                    .productSku(product.getSku())
                    .productName(product.getName())
                    .locationCode(location.getCode())
                    .build());

            // quantityBefore 可由扣减后数量反推，避免在扣减前额外执行一次存在竞态的 SELECT。
            stockMovementRepository.save(StockMovement.builder()
                    .movementType("OUTBOUND")
                    .productId(product.getId())
                    .locationId(location.getId())
                    .quantityChange(-quantity)
                    .quantityBefore(quantityAfter + quantity)
                    .quantityAfter(quantityAfter)
                    .sourceType("OUTBOUND_ORDER")
                    .sourceId(order.getId())
                    .sourceOrderNo(orderNo)
                    .build());

            responseItems.add(OutboundOrderResponse.Item.builder()
                    .productId(product.getId())
                    .productName(product.getName())
                    .sku(product.getSku())
                    .quantity(quantity)
                    .locationCode(location.getCode())
                    .quantityAfter(quantityAfter)
                    .build());
        }

        log.info("创建出库单成功: orderNo={}, customer={}, itemCount={}",
                orderNo, order.getCustomerName(), responseItems.size());
        return OutboundOrderResponse.builder()
                .id(order.getId())
                .orderNo(orderNo)
                .customerName(order.getCustomerName())
                .status(order.getStatus())
                .items(responseItems)
                .createdAt(order.getCreatedAt())
                .build();
    }

    private List<ResolvedOutboundItem> resolveAndValidateItems(
            List<OutboundOrderCreateRequest.OutboundItemRequest> items) {
        List<ResolvedOutboundItem> resolvedItems = new ArrayList<>(items.size());
        for (int index = 0; index < items.size(); index++) {
            OutboundOrderCreateRequest.OutboundItemRequest item = items.get(index);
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
            resolvedItems.add(new ResolvedOutboundItem(product, location, item.getQuantity()));
        }
        return resolvedItems;
    }

    private record ResolvedOutboundItem(Product product, Location location, long quantity) {
    }
}
