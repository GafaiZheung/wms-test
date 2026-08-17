package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import com.wms.entity.Inventory;
import com.wms.entity.Location;
import com.wms.entity.OutboundOrder;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboundOrderServiceTest {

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
    void shouldCreateOutboundOrderWithAtomicStockDeduction() {
        Product product = Product.builder()
                .id(1L).name("蓝牙耳机 Pro").sku("SKU-001").unit("个").build();
        Location location = Location.builder()
                .id(2L).warehouseId(1L).code("WH-A-01-02").status("OCCUPIED").build();
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(locationRepository.findByCode("WH-A-01-02")).thenReturn(Optional.of(location));
        when(orderNumberGenerator.nextOutboundOrderNo()).thenReturn("OUT-20260817-001");
        when(outboundOrderRepository.save(any(OutboundOrder.class))).thenAnswer(invocation -> {
            OutboundOrder order = invocation.getArgument(0);
            order.setId(10L);
            return order;
        });
        when(inventoryRepository.deductStock(1L, 2L, 5L)).thenReturn(1);
        when(inventoryRepository.findByProductIdAndLocationId(1L, 2L))
                .thenReturn(Optional.of(Inventory.builder()
                        .id(3L).productId(1L).locationId(2L).quantity(7L).build()));

        OutboundOrderResponse response = outboundOrderService.createOutboundOrder(
                request(1L, 5L, "WH-A-01-02"));

        assertEquals("OUT-20260817-001", response.getOrderNo());
        assertEquals("COMPLETED", response.getStatus());
        assertEquals(7L, response.getItems().get(0).getQuantityAfter());
        verify(inventoryRepository).deductStock(1L, 2L, 5L);
        verify(outboundOrderItemRepository).save(any());

        ArgumentCaptor<StockMovement> movementCaptor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movementCaptor.capture());
        StockMovement movement = movementCaptor.getValue();
        assertEquals(-5L, movement.getQuantityChange());
        assertEquals(12L, movement.getQuantityBefore());
        assertEquals(7L, movement.getQuantityAfter());
    }

    @Test
    void shouldRejectOutboundOrderWhenConditionalDeductionAffectsNoRows() {
        Product product = Product.builder()
                .id(1L).name("蓝牙耳机 Pro").sku("SKU-001").unit("个").build();
        Location location = Location.builder()
                .id(2L).warehouseId(1L).code("WH-A-01-02").status("OCCUPIED").build();
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(locationRepository.findByCode("WH-A-01-02")).thenReturn(Optional.of(location));
        when(orderNumberGenerator.nextOutboundOrderNo()).thenReturn("OUT-20260817-001");
        when(outboundOrderRepository.save(any(OutboundOrder.class))).thenAnswer(invocation -> {
            OutboundOrder order = invocation.getArgument(0);
            order.setId(10L);
            return order;
        });
        when(inventoryRepository.deductStock(1L, 2L, 8L)).thenReturn(0);
        when(inventoryRepository.findCurrentQuantityForUpdate(1L, 2L))
                .thenReturn(Optional.of(7L));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.createOutboundOrder(
                        request(1L, 8L, "WH-A-01-02")));

        assertEquals(409, exception.getCode());
        assertTrue(exception.getMessage().contains("需要8，可用7"));
        verify(outboundOrderItemRepository, never()).save(any());
        verify(stockMovementRepository, never()).save(any());
    }

    private OutboundOrderCreateRequest request(Long productId, Long quantity, String locationCode) {
        OutboundOrderCreateRequest.OutboundItemRequest item =
                new OutboundOrderCreateRequest.OutboundItemRequest();
        item.setProductId(productId);
        item.setQuantity(quantity);
        item.setLocationCode(locationCode);

        OutboundOrderCreateRequest request = new OutboundOrderCreateRequest();
        request.setCustomerName("客户X");
        request.setItems(List.of(item));
        return request;
    }
}
