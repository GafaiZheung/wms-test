package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.repository.InventoryRepository;
import com.wms.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private InventoryRepository inventoryRepository;

    private ProductService productService;

    @BeforeEach
    void setUp() {
        productService = new ProductService(productRepository, inventoryRepository);
    }

    @Test
    void shouldRejectDeletionWhenProductHasInventory() {
        long productId = 1L;
        when(productRepository.existsById(productId)).thenReturn(true);
        when(inventoryRepository.existsByProductId(productId)).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> productService.delete(productId)
        );

        assertEquals(400, exception.getCode());
        assertEquals("该商品存在关联库存，无法删除", exception.getMessage());
        verify(productRepository, never()).deleteById(productId);
    }

    @Test
    void shouldDeleteProductWhenItHasNoInventory() {
        long productId = 2L;
        when(productRepository.existsById(productId)).thenReturn(true);
        when(inventoryRepository.existsByProductId(productId)).thenReturn(false);

        productService.delete(productId);

        verify(productRepository).deleteById(productId);
    }
}
