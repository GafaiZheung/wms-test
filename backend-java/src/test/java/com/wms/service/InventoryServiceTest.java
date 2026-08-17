package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.common.PageResult;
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
import com.wms.repository.ProductRepository;
import com.wms.repository.StockMovementRepository;
import com.wms.repository.projection.InventoryView;
import com.wms.util.OrderNumberGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("库存 Service")
class InventoryServiceTest {

    private static final long PRODUCT_ID = 1L;
    private static final long LOCATION_ID = 2L;
    private static final long ORDER_ID = 10L;
    private static final long INBOUND_QUANTITY = 20L;
    private static final long QUANTITY_AFTER_INBOUND = 100L;
    private static final String ORDER_NO = "IN-20260817-001";
    private static final String LOCATION_CODE = "WH-A-01-02";
    private static final String PRODUCT_SKU = "SKU-001";
    private static final String PRODUCT_NAME = "蓝牙耳机 Pro";

    @Mock
    private InventoryRepository inventoryRepository;
    @Mock
    private InboundOrderRepository inboundOrderRepository;
    @Mock
    private InboundOrderItemRepository inboundOrderItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private LocationRepository locationRepository;
    @Mock
    private StockMovementRepository stockMovementRepository;
    @Mock
    private OrderNumberGenerator orderNumberGenerator;

    private InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(
                inventoryRepository,
                inboundOrderRepository,
                inboundOrderItemRepository,
                productRepository,
                locationRepository,
                stockMovementRepository,
                orderNumberGenerator
        );
    }

    @Nested
    @DisplayName("创建入库单")
    class CreateInboundOrder {

        @Test
        @DisplayName("正常入库时生成单据，并原子累加库存、落库明细和库存流水")
        void shouldCreateInboundOrderAndIncreaseInventory() {
            Location location = location(LOCATION_ID, LOCATION_CODE, "OCCUPIED");
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
            when(locationRepository.findByCode(LOCATION_CODE)).thenReturn(Optional.of(location));
            stubOrderCreation();
            stubQuantityAfterStockChange(LOCATION_ID, QUANTITY_AFTER_INBOUND);

            InboundOrderResponse response = inventoryService.createInboundOrder(
                    request(item(PRODUCT_ID, INBOUND_QUANTITY, LOCATION_CODE)));

            assertEquals(ORDER_ID, response.getId());
            assertEquals(ORDER_NO, response.getOrderNo());
            assertEquals("COMPLETED", response.getStatus());
            assertEquals("供应商A", response.getSupplierName());
            assertEquals(1, response.getItems().size());
            InboundOrderResponse.Item responseItem = response.getItems().get(0);
            assertEquals(PRODUCT_ID, responseItem.getProductId());
            assertEquals(PRODUCT_NAME, responseItem.getProductName());
            assertEquals(PRODUCT_SKU, responseItem.getSku());
            assertEquals(INBOUND_QUANTITY, responseItem.getQuantity());
            assertEquals(LOCATION_CODE, responseItem.getLocationCode());

            verify(inventoryRepository).addStock(PRODUCT_ID, LOCATION_ID, INBOUND_QUANTITY);

            InboundOrderItem savedItem = captureSavedItem();
            assertEquals(ORDER_ID, savedItem.getOrderId());
            assertEquals(1, savedItem.getLineNo());
            assertEquals(PRODUCT_ID, savedItem.getProductId());
            assertEquals(LOCATION_ID, savedItem.getLocationId());
            assertEquals(INBOUND_QUANTITY, savedItem.getQuantity());
            assertEquals(PRODUCT_SKU, savedItem.getProductSku());
            assertEquals(PRODUCT_NAME, savedItem.getProductName());
            assertEquals(LOCATION_CODE, savedItem.getLocationCode());

            StockMovement movement = captureSavedMovement();
            assertEquals("INBOUND", movement.getMovementType());
            assertEquals(PRODUCT_ID, movement.getProductId());
            assertEquals(LOCATION_ID, movement.getLocationId());
            assertEquals(INBOUND_QUANTITY, movement.getQuantityChange());
            assertEquals(QUANTITY_AFTER_INBOUND - INBOUND_QUANTITY, movement.getQuantityBefore());
            assertEquals(QUANTITY_AFTER_INBOUND, movement.getQuantityAfter());
            assertEquals("INBOUND_ORDER", movement.getSourceType());
            assertEquals(ORDER_ID, movement.getSourceId());
            assertEquals(ORDER_NO, movement.getSourceOrderNo());

            // 库位已是 OCCUPIED，不应产生多余的库位更新。
            verify(locationRepository, never()).save(any());
        }

        @Test
        @DisplayName("多明细入库时逐行累加库存并按顺序生成行号")
        void shouldIncreaseStockForEveryLineWithSequentialLineNumbers() {
            long secondLocationId = 3L;
            String secondLocationCode = "WH-A-01-03";
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
            when(locationRepository.findByCode(LOCATION_CODE))
                    .thenReturn(Optional.of(location(LOCATION_ID, LOCATION_CODE, "OCCUPIED")));
            when(locationRepository.findByCode(secondLocationCode))
                    .thenReturn(Optional.of(location(secondLocationId, secondLocationCode, "OCCUPIED")));
            stubOrderCreation();
            stubQuantityAfterStockChange(LOCATION_ID, QUANTITY_AFTER_INBOUND);
            stubQuantityAfterStockChange(secondLocationId, 5L);

            InboundOrderResponse response = inventoryService.createInboundOrder(request(
                    item(PRODUCT_ID, INBOUND_QUANTITY, LOCATION_CODE),
                    item(PRODUCT_ID, 5L, secondLocationCode)));

            assertEquals(2, response.getItems().size());
            verify(inventoryRepository).addStock(PRODUCT_ID, LOCATION_ID, INBOUND_QUANTITY);
            verify(inventoryRepository).addStock(PRODUCT_ID, secondLocationId, 5L);

            ArgumentCaptor<InboundOrderItem> itemCaptor =
                    ArgumentCaptor.forClass(InboundOrderItem.class);
            verify(inboundOrderItemRepository, times(2)).save(itemCaptor.capture());
            assertEquals(List.of(1, 2), itemCaptor.getAllValues().stream()
                    .map(InboundOrderItem::getLineNo)
                    .toList());
            assertEquals(List.of(LOCATION_CODE, secondLocationCode), itemCaptor.getAllValues()
                    .stream()
                    .map(InboundOrderItem::getLocationCode)
                    .toList());
        }

        @Test
        @DisplayName("空闲库位入库后置为占用状态")
        void shouldOccupyFreeLocationAfterInbound() {
            Location freeLocation = location(LOCATION_ID, LOCATION_CODE, "FREE");
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
            when(locationRepository.findByCode(LOCATION_CODE))
                    .thenReturn(Optional.of(freeLocation));
            stubOrderCreation();
            stubQuantityAfterStockChange(LOCATION_ID, QUANTITY_AFTER_INBOUND);

            inventoryService.createInboundOrder(
                    request(item(PRODUCT_ID, INBOUND_QUANTITY, LOCATION_CODE)));

            ArgumentCaptor<Location> locationCaptor = ArgumentCaptor.forClass(Location.class);
            verify(locationRepository).save(locationCaptor.capture());
            assertEquals("OCCUPIED", locationCaptor.getValue().getStatus());
        }

        @Test
        @DisplayName("商品不存在时在任何写操作前失败")
        void shouldFailBeforeWritingWhenProductDoesNotExist() {
            when(productRepository.findById(99L)).thenReturn(Optional.empty());

            BusinessException exception = assertThrows(
                    BusinessException.class,
                    () -> inventoryService.createInboundOrder(
                            request(item(99L, INBOUND_QUANTITY, LOCATION_CODE)))
            );

            assertEquals(404, exception.getCode());
            assertEquals("第1行商品不存在: 99", exception.getMessage());
            verifyNothingWasWritten();
        }

        @Test
        @DisplayName("库位不存在时在任何写操作前失败，避免留下不完整单据或错误库存")
        void shouldFailBeforeWritingWhenLocationDoesNotExist() {
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
            when(locationRepository.findByCode("UNKNOWN")).thenReturn(Optional.empty());

            BusinessException exception = assertThrows(
                    BusinessException.class,
                    () -> inventoryService.createInboundOrder(
                            request(item(PRODUCT_ID, INBOUND_QUANTITY, "UNKNOWN")))
            );

            assertEquals(404, exception.getCode());
            assertEquals("第1行库位不存在: UNKNOWN", exception.getMessage());
            verifyNothingWasWritten();
        }

        @Test
        @DisplayName("库位已停用时在任何写操作前失败")
        void shouldFailBeforeWritingWhenLocationIsDisabled() {
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
            when(locationRepository.findByCode(LOCATION_CODE))
                    .thenReturn(Optional.of(location(LOCATION_ID, LOCATION_CODE, "DISABLED")));

            BusinessException exception = assertThrows(
                    BusinessException.class,
                    () -> inventoryService.createInboundOrder(
                            request(item(PRODUCT_ID, INBOUND_QUANTITY, LOCATION_CODE)))
            );

            assertEquals(400, exception.getCode());
            assertEquals("第1行库位已停用: " + LOCATION_CODE, exception.getMessage());
            verifyNothingWasWritten();
        }

        @Test
        @DisplayName("库存累加后读不到库存记录时中断事务，不写入库存流水")
        void shouldFailWhenInventoryIsMissingAfterStockIncrease() {
            when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
            when(locationRepository.findByCode(LOCATION_CODE))
                    .thenReturn(Optional.of(location(LOCATION_ID, LOCATION_CODE, "OCCUPIED")));
            stubOrderCreation();
            when(inventoryRepository.findByProductIdAndLocationId(PRODUCT_ID, LOCATION_ID))
                    .thenReturn(Optional.empty());

            assertThrows(
                    IllegalStateException.class,
                    () -> inventoryService.createInboundOrder(
                            request(item(PRODUCT_ID, INBOUND_QUANTITY, LOCATION_CODE)))
            );

            verify(stockMovementRepository, never()).save(any());
        }

        private void stubOrderCreation() {
            when(orderNumberGenerator.nextInboundOrderNo()).thenReturn(ORDER_NO);
            when(inboundOrderRepository.save(any(InboundOrder.class))).thenAnswer(invocation -> {
                InboundOrder order = invocation.getArgument(0);
                order.setId(ORDER_ID);
                return order;
            });
        }

        /**
         * addStock 的返回值不参与业务判断，这里只约定累加后数据库中的库存数量。
         */
        private void stubQuantityAfterStockChange(long locationId, long quantityAfter) {
            when(inventoryRepository.findByProductIdAndLocationId(PRODUCT_ID, locationId))
                    .thenReturn(Optional.of(Inventory.builder()
                            .id(100L + locationId)
                            .productId(PRODUCT_ID)
                            .locationId(locationId)
                            .quantity(quantityAfter)
                            .build()));
        }

        private InboundOrderItem captureSavedItem() {
            ArgumentCaptor<InboundOrderItem> captor =
                    ArgumentCaptor.forClass(InboundOrderItem.class);
            verify(inboundOrderItemRepository).save(captor.capture());
            return captor.getValue();
        }

        private StockMovement captureSavedMovement() {
            ArgumentCaptor<StockMovement> captor = ArgumentCaptor.forClass(StockMovement.class);
            verify(stockMovementRepository).save(captor.capture());
            return captor.getValue();
        }

        private void verifyNothingWasWritten() {
            verifyNoInteractions(orderNumberGenerator, inboundOrderRepository,
                    inboundOrderItemRepository, inventoryRepository, stockMovementRepository);
            verify(locationRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("库存查询")
    class QueryInventory {

        @Test
        @DisplayName("清理筛选条件后交给数据库分页，并完整映射查询投影")
        void shouldQueryInventoryWithDatabasePaginationAndProjection() {
            LocalDateTime updatedAt = LocalDateTime.of(2026, 8, 17, 10, 30);
            InventoryView row = new InventoryRow(PRODUCT_ID, PRODUCT_NAME, PRODUCT_SKU,
                    LOCATION_CODE, "上海仓", 8L, updatedAt);
            PageRequest expectedPageable = PageRequest.of(1, 20);
            when(inventoryRepository.searchInventory("SKU", 1L, "WH-A", expectedPageable))
                    .thenReturn(new PageImpl<>(List.of(row), expectedPageable, 21));

            PageResult<InventoryResponse> result = inventoryService.queryInventory(
                    "  SKU  ", 1L, " WH-A ", 2, 20);

            assertEquals(21, result.getTotal());
            assertEquals(2, result.getPage());
            assertEquals(20, result.getPageSize());
            assertEquals(1, result.getList().size());
            InventoryResponse item = result.getList().get(0);
            assertEquals(PRODUCT_ID, item.getProductId());
            assertEquals(PRODUCT_NAME, item.getProductName());
            assertEquals(PRODUCT_SKU, item.getSku());
            assertEquals(LOCATION_CODE, item.getLocationCode());
            assertEquals("上海仓", item.getWarehouseName());
            assertEquals(8L, item.getQuantity());
            assertEquals(updatedAt, item.getUpdatedAt());
            verify(inventoryRepository).searchInventory("SKU", 1L, "WH-A", expectedPageable);
        }

        @Test
        @DisplayName("空白筛选条件按未筛选处理")
        void shouldTreatBlankFiltersAsNoFilter() {
            PageRequest expectedPageable = PageRequest.of(0, 20);
            when(inventoryRepository.searchInventory(null, null, null, expectedPageable))
                    .thenReturn(new PageImpl<>(List.of(), expectedPageable, 0));

            PageResult<InventoryResponse> result =
                    inventoryService.queryInventory("   ", null, "", 1, 20);

            assertEquals(0, result.getTotal());
            assertEquals(List.of(), result.getList());
            verify(inventoryRepository).searchInventory(null, null, null, expectedPageable);
        }

        @Test
        @DisplayName("允许查询上限 100 条")
        void shouldAcceptMaximumPageSize() {
            PageRequest expectedPageable = PageRequest.of(0, 100);
            when(inventoryRepository.searchInventory(null, null, null, expectedPageable))
                    .thenReturn(new PageImpl<>(List.of(), expectedPageable, 0));

            inventoryService.queryInventory(null, null, null, 1, 100);

            verify(inventoryRepository).searchInventory(null, null, null, expectedPageable);
        }

        @Test
        @DisplayName("非法页码在访问数据库前被拒绝")
        void shouldRejectInvalidPageBeforeQueryingDatabase() {
            BusinessException exception = assertThrows(
                    BusinessException.class,
                    () -> inventoryService.queryInventory(null, null, null, 0, 20)
            );

            assertEquals(400, exception.getCode());
            assertEquals("page 必须大于等于 1", exception.getMessage());
            verifyNoInteractions(inventoryRepository);
        }

        @ParameterizedTest(name = "pageSize={0}")
        @ValueSource(ints = {0, 101})
        @DisplayName("越界的每页条数在访问数据库前被拒绝")
        void shouldRejectInvalidPageSizeBeforeQueryingDatabase(int pageSize) {
            BusinessException exception = assertThrows(
                    BusinessException.class,
                    () -> inventoryService.queryInventory(null, null, null, 1, pageSize)
            );

            assertEquals(400, exception.getCode());
            assertEquals("pageSize 必须在 1 到 100 之间", exception.getMessage());
            verifyNoInteractions(inventoryRepository);
        }

        @Test
        @DisplayName("非正数仓库编号在访问数据库前被拒绝")
        void shouldRejectNonPositiveWarehouseIdBeforeQueryingDatabase() {
            BusinessException exception = assertThrows(
                    BusinessException.class,
                    () -> inventoryService.queryInventory(null, 0L, null, 1, 20)
            );

            assertEquals(400, exception.getCode());
            assertEquals("warehouseId 必须为正整数", exception.getMessage());
            verifyNoInteractions(inventoryRepository);
        }
    }

    private Product product() {
        return Product.builder()
                .id(PRODUCT_ID).name(PRODUCT_NAME).sku(PRODUCT_SKU).unit("个").build();
    }

    private Location location(long id, String code, String status) {
        return Location.builder()
                .id(id).warehouseId(1L).code(code).status(status).build();
    }

    private InboundOrderCreateRequest request(
            InboundOrderCreateRequest.InboundItemRequest... items) {
        InboundOrderCreateRequest request = new InboundOrderCreateRequest();
        request.setSupplierName("供应商A");
        request.setItems(List.of(items));
        return request;
    }

    private InboundOrderCreateRequest.InboundItemRequest item(
            Long productId, Long quantity, String locationCode) {
        InboundOrderCreateRequest.InboundItemRequest item =
                new InboundOrderCreateRequest.InboundItemRequest();
        item.setProductId(productId);
        item.setQuantity(quantity);
        item.setLocationCode(locationCode);
        return item;
    }

    /**
     * 库存查询投影的测试替身，避免为 7 个只读字段逐个打桩。
     */
    private record InventoryRow(Long productId, String productName, String sku,
                                String locationCode, String warehouseName,
                                Long quantity, LocalDateTime updatedAt) implements InventoryView {

        @Override
        public Long getProductId() {
            return productId;
        }

        @Override
        public String getProductName() {
            return productName;
        }

        @Override
        public String getSku() {
            return sku;
        }

        @Override
        public String getLocationCode() {
            return locationCode;
        }

        @Override
        public String getWarehouseName() {
            return warehouseName;
        }

        @Override
        public Long getQuantity() {
            return quantity;
        }

        @Override
        public LocalDateTime getUpdatedAt() {
            return updatedAt;
        }
    }
}
