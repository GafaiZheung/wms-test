package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.common.PageResult;
import com.wms.dto.InboundOrderCreateRequest;
import com.wms.dto.InboundOrderResponse;
import com.wms.dto.InventoryResponse;
import com.wms.entity.InboundOrder;
import com.wms.entity.Inventory;
import com.wms.entity.Location;
import com.wms.entity.Product;
import com.wms.repository.InboundOrderItemRepository;
import com.wms.repository.InboundOrderRepository;
import com.wms.repository.InventoryRepository;
import com.wms.repository.LocationRepository;
import com.wms.repository.ProductRepository;
import com.wms.repository.StockMovementRepository;
import com.wms.repository.projection.InventoryView;
import com.wms.util.OrderNumberGenerator;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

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

    @Test
    void shouldCreateInboundOrderAndIncreaseInventory() {
        Product product = Product.builder()
                .id(1L).name("蓝牙耳机 Pro").sku("SKU-001").unit("个").build();
        Location location = Location.builder()
                .id(2L).warehouseId(1L).code("WH-A-01-02").status("OCCUPIED").build();

        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(locationRepository.findByCode("WH-A-01-02")).thenReturn(Optional.of(location));
        when(orderNumberGenerator.nextInboundOrderNo()).thenReturn("IN-20260817-001");
        when(inboundOrderRepository.save(any(InboundOrder.class))).thenAnswer(invocation -> {
            InboundOrder order = invocation.getArgument(0);
            order.setId(10L);
            return order;
        });
        when(inventoryRepository.addStock(1L, 2L, 20L)).thenReturn(1);
        when(inventoryRepository.findByProductIdAndLocationId(1L, 2L))
                .thenReturn(Optional.of(Inventory.builder()
                        .id(3L).productId(1L).locationId(2L).quantity(100L).build()));

        InboundOrderResponse response = inventoryService.createInboundOrder(
                request(1L, 20L, "WH-A-01-02")
        );

        assertEquals(10L, response.getId());
        assertEquals("COMPLETED", response.getStatus());
        assertEquals("IN-", response.getOrderNo().substring(0, 3));
        assertEquals(1, response.getItems().size());
        assertEquals(20L, response.getItems().get(0).getQuantity());
        verify(inventoryRepository).addStock(1L, 2L, 20L);
        verify(inboundOrderItemRepository).save(any());
        verify(stockMovementRepository).save(any());
    }

    @Test
    void shouldFailBeforeWritingWhenLocationDoesNotExist() {
        Product product = Product.builder()
                .id(1L).name("蓝牙耳机 Pro").sku("SKU-001").unit("个").build();
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(locationRepository.findByCode("UNKNOWN")).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> inventoryService.createInboundOrder(request(1L, 20L, "UNKNOWN"))
        );

        assertEquals(404, exception.getCode());
        verifyNoInteractions(orderNumberGenerator, inboundOrderRepository);
        verify(inventoryRepository, never()).addStock(any(), any(), any());
    }

    @Test
    void shouldQueryInventoryWithDatabasePaginationAndProjection() {
        LocalDateTime updatedAt = LocalDateTime.of(2026, 8, 17, 10, 30);
        InventoryView view = mock(InventoryView.class);
        when(view.getProductId()).thenReturn(1L);
        when(view.getProductName()).thenReturn("蓝牙耳机 Pro");
        when(view.getSku()).thenReturn("SKU-001");
        when(view.getLocationCode()).thenReturn("WH-A-01-02");
        when(view.getWarehouseName()).thenReturn("上海仓");
        when(view.getQuantity()).thenReturn(8L);
        when(view.getUpdatedAt()).thenReturn(updatedAt);

        PageRequest pageable = PageRequest.of(1, 20);
        when(inventoryRepository.searchInventory("SKU", 1L, "WH-A", pageable))
                .thenReturn(new PageImpl<>(List.of(view), pageable, 21));

        PageResult<InventoryResponse> result = inventoryService.queryInventory(
                "  SKU  ", 1L, " WH-A ", 2, 20);

        assertEquals(21, result.getTotal());
        assertEquals(2, result.getPage());
        assertEquals(20, result.getPageSize());
        assertEquals(1, result.getList().size());
        assertEquals("蓝牙耳机 Pro", result.getList().get(0).getProductName());
        assertEquals(8L, result.getList().get(0).getQuantity());
        assertEquals(updatedAt, result.getList().get(0).getUpdatedAt());
        verify(inventoryRepository).searchInventory("SKU", 1L, "WH-A", pageable);
    }

    @Test
    void shouldRejectInvalidInventoryPaginationBeforeQueryingDatabase() {
        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> inventoryService.queryInventory(null, null, null, 0, 20)
        );

        assertEquals("page 必须大于等于 1", exception.getMessage());
        verify(inventoryRepository, never()).searchInventory(any(), any(), any(), any());
    }

    private InboundOrderCreateRequest request(Long productId, Long quantity, String locationCode) {
        InboundOrderCreateRequest.InboundItemRequest item =
                new InboundOrderCreateRequest.InboundItemRequest();
        item.setProductId(productId);
        item.setQuantity(quantity);
        item.setLocationCode(locationCode);

        InboundOrderCreateRequest request = new InboundOrderCreateRequest();
        request.setSupplierName("供应商A");
        request.setItems(List.of(item));
        return request;
    }
}
