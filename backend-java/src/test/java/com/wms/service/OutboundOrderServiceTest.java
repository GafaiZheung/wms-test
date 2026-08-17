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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("出库单 Service")
class OutboundOrderServiceTest {

    private static final long PRODUCT_ID = 1L;
    private static final long LOCATION_ID = 2L;
    private static final long ORDER_ID = 10L;
    private static final long OUTBOUND_QUANTITY = 5L;
    private static final long QUANTITY_AFTER_OUTBOUND = 7L;
    private static final String ORDER_NO = "OUT-20260817-001";
    private static final String LOCATION_CODE = "WH-A-01-02";
    private static final String PRODUCT_SKU = "SKU-001";
    private static final String PRODUCT_NAME = "蓝牙耳机 Pro";

    @Mock
    private OutboundOrderRepository outboundOrderRepository;
    @Mock
    private OutboundOrderItemRepository outboundOrderItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private LocationRepository locationRepository;
    @Mock
    private InventoryRepository inventoryRepository;
    @Mock
    private StockMovementRepository stockMovementRepository;
    @Mock
    private OrderNumberGenerator orderNumberGenerator;

    private OutboundOrderService outboundOrderService;

    @BeforeEach
    void setUp() {
        outboundOrderService = new OutboundOrderService(
                outboundOrderRepository,
                outboundOrderItemRepository,
                productRepository,
                locationRepository,
                inventoryRepository,
                stockMovementRepository,
                orderNumberGenerator
        );
    }

    @Test
    @DisplayName("正常出库通过条件更新扣减库存，并记录明细和负数库存流水")
    void shouldCreateOutboundOrderWithAtomicStockDeduction() {
        stubProductAndLocation(PRODUCT_ID, PRODUCT_SKU, PRODUCT_NAME, LOCATION_ID,
                LOCATION_CODE, "OCCUPIED");
        stubOrderCreation();
        when(inventoryRepository.deductStock(PRODUCT_ID, LOCATION_ID, OUTBOUND_QUANTITY))
                .thenReturn(1);
        stubQuantityAfterDeduction(LOCATION_ID, QUANTITY_AFTER_OUTBOUND);

        OutboundOrderResponse response = outboundOrderService.createOutboundOrder(
                request(item(PRODUCT_ID, OUTBOUND_QUANTITY, LOCATION_CODE)));

        assertEquals(ORDER_ID, response.getId());
        assertEquals(ORDER_NO, response.getOrderNo());
        assertEquals("COMPLETED", response.getStatus());
        assertEquals("客户X", response.getCustomerName());
        assertEquals(1, response.getItems().size());
        OutboundOrderResponse.Item responseItem = response.getItems().get(0);
        assertEquals(PRODUCT_ID, responseItem.getProductId());
        assertEquals(PRODUCT_NAME, responseItem.getProductName());
        assertEquals(PRODUCT_SKU, responseItem.getSku());
        assertEquals(OUTBOUND_QUANTITY, responseItem.getQuantity());
        assertEquals(LOCATION_CODE, responseItem.getLocationCode());
        assertEquals(QUANTITY_AFTER_OUTBOUND, responseItem.getQuantityAfter());

        verify(inventoryRepository).deductStock(PRODUCT_ID, LOCATION_ID, OUTBOUND_QUANTITY);
        // 条件扣减已经完成校验，不应再出现扣减前的库存读取。
        verify(inventoryRepository, never()).findCurrentQuantityForUpdate(anyLong(), anyLong());

        OutboundOrderItem savedItem = captureSavedItem();
        assertEquals(ORDER_ID, savedItem.getOrderId());
        assertEquals(1, savedItem.getLineNo());
        assertEquals(PRODUCT_ID, savedItem.getProductId());
        assertEquals(LOCATION_ID, savedItem.getLocationId());
        assertEquals(OUTBOUND_QUANTITY, savedItem.getQuantity());
        assertEquals(PRODUCT_SKU, savedItem.getProductSku());
        assertEquals(PRODUCT_NAME, savedItem.getProductName());
        assertEquals(LOCATION_CODE, savedItem.getLocationCode());

        StockMovement movement = captureSavedMovement();
        assertEquals("OUTBOUND", movement.getMovementType());
        assertEquals(PRODUCT_ID, movement.getProductId());
        assertEquals(LOCATION_ID, movement.getLocationId());
        assertEquals(-OUTBOUND_QUANTITY, movement.getQuantityChange());
        assertEquals(QUANTITY_AFTER_OUTBOUND + OUTBOUND_QUANTITY, movement.getQuantityBefore());
        assertEquals(QUANTITY_AFTER_OUTBOUND, movement.getQuantityAfter());
        assertEquals("OUTBOUND_ORDER", movement.getSourceType());
        assertEquals(ORDER_ID, movement.getSourceId());
        assertEquals(ORDER_NO, movement.getSourceOrderNo());
    }

    @Test
    @DisplayName("条件扣减未命中时返回库存不足，并带上锁定读取到的可用数量")
    void shouldRejectOutboundOrderWhenConditionalDeductionAffectsNoRows() {
        stubProductAndLocation(PRODUCT_ID, PRODUCT_SKU, PRODUCT_NAME, LOCATION_ID,
                LOCATION_CODE, "OCCUPIED");
        stubOrderCreation();
        when(inventoryRepository.deductStock(PRODUCT_ID, LOCATION_ID, 8L)).thenReturn(0);
        when(inventoryRepository.findCurrentQuantityForUpdate(PRODUCT_ID, LOCATION_ID))
                .thenReturn(Optional.of(QUANTITY_AFTER_OUTBOUND));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.createOutboundOrder(
                        request(item(PRODUCT_ID, 8L, LOCATION_CODE))));

        assertEquals(409, exception.getCode());
        assertEquals("第1行库存不足: " + PRODUCT_SKU + " / " + LOCATION_CODE + "，需要8，可用7",
                exception.getMessage());
        verify(outboundOrderItemRepository, never()).save(any());
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    @DisplayName("库存记录不存在时按可用数量 0 提示库存不足")
    void shouldReportZeroAvailableWhenInventoryRecordIsMissing() {
        stubProductAndLocation(PRODUCT_ID, PRODUCT_SKU, PRODUCT_NAME, LOCATION_ID,
                LOCATION_CODE, "OCCUPIED");
        stubOrderCreation();
        when(inventoryRepository.deductStock(PRODUCT_ID, LOCATION_ID, OUTBOUND_QUANTITY))
                .thenReturn(0);
        when(inventoryRepository.findCurrentQuantityForUpdate(PRODUCT_ID, LOCATION_ID))
                .thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.createOutboundOrder(
                        request(item(PRODUCT_ID, OUTBOUND_QUANTITY, LOCATION_CODE))));

        assertEquals(409, exception.getCode());
        assertEquals("第1行库存不足: " + PRODUCT_SKU + " / " + LOCATION_CODE + "，需要5，可用0",
                exception.getMessage());
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    @DisplayName("多明细中间行库存不足时立即中断，剩余明细不再写入（整单由事务回滚）")
    void shouldStopAtFirstInsufficientLineInMultiLineOrder() {
        long secondProductId = 5L;
        long secondLocationId = 6L;
        String secondSku = "SKU-002";
        String secondLocationCode = "WH-B-01-01";
        stubProductAndLocation(PRODUCT_ID, PRODUCT_SKU, PRODUCT_NAME, LOCATION_ID,
                LOCATION_CODE, "OCCUPIED");
        stubProductAndLocation(secondProductId, secondSku, "无线充电器", secondLocationId,
                secondLocationCode, "OCCUPIED");
        stubOrderCreation();
        when(inventoryRepository.deductStock(PRODUCT_ID, LOCATION_ID, OUTBOUND_QUANTITY))
                .thenReturn(1);
        stubQuantityAfterDeduction(LOCATION_ID, QUANTITY_AFTER_OUTBOUND);
        when(inventoryRepository.deductStock(secondProductId, secondLocationId, 3L))
                .thenReturn(0);
        when(inventoryRepository.findCurrentQuantityForUpdate(secondProductId, secondLocationId))
                .thenReturn(Optional.of(1L));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.createOutboundOrder(request(
                        item(PRODUCT_ID, OUTBOUND_QUANTITY, LOCATION_CODE),
                        item(secondProductId, 3L, secondLocationCode))));

        assertEquals(409, exception.getCode());
        assertEquals("第2行库存不足: " + secondSku + " / " + secondLocationCode + "，需要3，可用1",
                exception.getMessage());
        verify(outboundOrderItemRepository, times(1)).save(any());
        verify(stockMovementRepository, times(1)).save(any());
        verify(inventoryRepository, never()).findByProductIdAndLocationId(
                secondProductId, secondLocationId);
    }

    @Test
    @DisplayName("商品不存在时在任何写操作前失败")
    void shouldFailBeforeWritingWhenProductDoesNotExist() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.createOutboundOrder(
                        request(item(99L, OUTBOUND_QUANTITY, LOCATION_CODE))));

        assertEquals(404, exception.getCode());
        assertEquals("第1行商品不存在: 99", exception.getMessage());
        verifyNothingWasWritten();
    }

    @Test
    @DisplayName("库位不存在时在任何写操作前失败")
    void shouldFailBeforeWritingWhenLocationDoesNotExist() {
        when(productRepository.findById(PRODUCT_ID))
                .thenReturn(Optional.of(product(PRODUCT_ID, PRODUCT_SKU, PRODUCT_NAME)));
        when(locationRepository.findByCode("UNKNOWN")).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.createOutboundOrder(
                        request(item(PRODUCT_ID, OUTBOUND_QUANTITY, "UNKNOWN"))));

        assertEquals(404, exception.getCode());
        assertEquals("第1行库位不存在: UNKNOWN", exception.getMessage());
        verifyNothingWasWritten();
    }

    @Test
    @DisplayName("库位已停用时在任何写操作前失败")
    void shouldFailBeforeWritingWhenLocationIsDisabled() {
        stubProductAndLocation(PRODUCT_ID, PRODUCT_SKU, PRODUCT_NAME, LOCATION_ID,
                LOCATION_CODE, "DISABLED");

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.createOutboundOrder(
                        request(item(PRODUCT_ID, OUTBOUND_QUANTITY, LOCATION_CODE))));

        assertEquals(400, exception.getCode());
        assertEquals("第1行库位已停用: " + LOCATION_CODE, exception.getMessage());
        verifyNothingWasWritten();
    }

    private void stubProductAndLocation(long productId, String sku, String name,
                                        long locationId, String locationCode, String status) {
        when(productRepository.findById(productId))
                .thenReturn(Optional.of(product(productId, sku, name)));
        when(locationRepository.findByCode(locationCode)).thenReturn(Optional.of(Location.builder()
                .id(locationId).warehouseId(1L).code(locationCode).status(status).build()));
    }

    private void stubOrderCreation() {
        when(orderNumberGenerator.nextOutboundOrderNo()).thenReturn(ORDER_NO);
        when(outboundOrderRepository.save(any(OutboundOrder.class))).thenAnswer(invocation -> {
            OutboundOrder order = invocation.getArgument(0);
            order.setId(ORDER_ID);
            return order;
        });
    }

    /**
     * deductStock 会清理持久化上下文，这里约定扣减后重新读取到的库存数量。
     */
    private void stubQuantityAfterDeduction(long locationId, long quantityAfter) {
        when(inventoryRepository.findByProductIdAndLocationId(PRODUCT_ID, locationId))
                .thenReturn(Optional.of(Inventory.builder()
                        .id(100L + locationId)
                        .productId(PRODUCT_ID)
                        .locationId(locationId)
                        .quantity(quantityAfter)
                        .build()));
    }

    private OutboundOrderItem captureSavedItem() {
        ArgumentCaptor<OutboundOrderItem> captor =
                ArgumentCaptor.forClass(OutboundOrderItem.class);
        verify(outboundOrderItemRepository).save(captor.capture());
        return captor.getValue();
    }

    private StockMovement captureSavedMovement() {
        ArgumentCaptor<StockMovement> captor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(captor.capture());
        return captor.getValue();
    }

    private void verifyNothingWasWritten() {
        verifyNoInteractions(orderNumberGenerator, outboundOrderRepository,
                outboundOrderItemRepository, inventoryRepository, stockMovementRepository);
    }

    private Product product(long id, String sku, String name) {
        return Product.builder().id(id).name(name).sku(sku).unit("个").build();
    }

    private OutboundOrderCreateRequest request(
            OutboundOrderCreateRequest.OutboundItemRequest... items) {
        OutboundOrderCreateRequest request = new OutboundOrderCreateRequest();
        request.setCustomerName("客户X");
        request.setItems(List.of(items));
        return request;
    }

    private OutboundOrderCreateRequest.OutboundItemRequest item(
            Long productId, Long quantity, String locationCode) {
        OutboundOrderCreateRequest.OutboundItemRequest item =
                new OutboundOrderCreateRequest.OutboundItemRequest();
        item.setProductId(productId);
        item.setQuantity(quantity);
        item.setLocationCode(locationCode);
        return item;
    }
}
