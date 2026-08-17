package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.dto.InboundOrderCreateRequest;
import com.wms.dto.InboundOrderResponse;
import com.wms.entity.InboundOrder;
import com.wms.entity.Inventory;
import com.wms.entity.Location;
import com.wms.entity.Product;
import com.wms.repository.InboundOrderItemRepository;
import com.wms.repository.InboundOrderRepository;
import com.wms.repository.InventoryRepository;
import com.wms.repository.LocationRepository;
import com.wms.repository.OrderSequenceRepository;
import com.wms.repository.ProductRepository;
import com.wms.repository.StockMovementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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
    private OrderSequenceRepository orderSequenceRepository;
    @Mock
    private StockMovementRepository stockMovementRepository;

    private InventoryService inventoryService;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(
                inventoryRepository,
                inboundOrderRepository,
                inboundOrderItemRepository,
                productRepository,
                locationRepository,
                orderSequenceRepository,
                stockMovementRepository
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
        when(orderSequenceRepository.currentConnectionSequence()).thenReturn(1L);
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
        verifyNoInteractions(orderSequenceRepository, inboundOrderRepository);
        verify(inventoryRepository, never()).addStock(any(), any(), any());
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
