package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.dto.ProductCreateRequest;
import com.wms.dto.ProductResponse;
import com.wms.dto.ProductUpdateRequest;
import com.wms.entity.Product;
import com.wms.repository.InventoryRepository;
import com.wms.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("商品 Service")
class ProductServiceTest {

    private static final long PRODUCT_ID = 1L;
    private static final String PRODUCT_SKU = "SKU-001";
    private static final String PRODUCT_NAME = "蓝牙耳机 Pro";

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
    @DisplayName("删除不存在的商品时返回 404，不再检查库存")
    void shouldRejectDeletionWhenProductDoesNotExist() {
        when(productRepository.existsById(PRODUCT_ID)).thenReturn(false);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> productService.delete(PRODUCT_ID)
        );

        assertEquals(404, exception.getCode());
        assertEquals("商品不存在", exception.getMessage());
        verifyNoInteractions(inventoryRepository);
        verify(productRepository, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("商品存在关联库存时拒绝删除，防止产生孤儿库存记录")
    void shouldRejectDeletionWhenProductHasInventory() {
        when(productRepository.existsById(PRODUCT_ID)).thenReturn(true);
        when(inventoryRepository.existsByProductId(PRODUCT_ID)).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> productService.delete(PRODUCT_ID)
        );

        assertEquals(400, exception.getCode());
        assertEquals("该商品存在关联库存，无法删除", exception.getMessage());
        verify(productRepository, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("商品没有关联库存时正常删除")
    void shouldDeleteProductWhenItHasNoInventory() {
        when(productRepository.existsById(PRODUCT_ID)).thenReturn(true);
        when(inventoryRepository.existsByProductId(PRODUCT_ID)).thenReturn(false);

        productService.delete(PRODUCT_ID);

        verify(productRepository).deleteById(PRODUCT_ID);
    }

    @Test
    @DisplayName("SKU 已存在时拒绝创建商品")
    void shouldRejectCreationWhenSkuAlreadyExists() {
        when(productRepository.existsBySku(PRODUCT_SKU)).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> productService.create(createRequest(PRODUCT_NAME, PRODUCT_SKU, "个"))
        );

        assertEquals(400, exception.getCode());
        assertEquals("SKU已存在: " + PRODUCT_SKU, exception.getMessage());
        verify(productRepository, never()).save(any());
    }

    @Test
    @DisplayName("未指定单位时创建商品回落到默认单位")
    void shouldCreateProductWithDefaultUnitWhenUnitIsNotProvided() {
        when(productRepository.existsBySku(PRODUCT_SKU)).thenReturn(false);
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            product.setId(PRODUCT_ID);
            return product;
        });

        ProductResponse response =
                productService.create(createRequest(PRODUCT_NAME, PRODUCT_SKU, null));

        ArgumentCaptor<Product> productCaptor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(productCaptor.capture());
        assertEquals("个", productCaptor.getValue().getUnit());
        assertEquals(PRODUCT_NAME, productCaptor.getValue().getName());
        assertEquals(PRODUCT_SKU, productCaptor.getValue().getSku());
        assertEquals(PRODUCT_ID, response.getId());
        assertEquals(PRODUCT_NAME, response.getName());
        assertEquals(PRODUCT_SKU, response.getSku());
        assertEquals("个", response.getUnit());
    }

    @Test
    @DisplayName("更新不存在的商品时返回 404")
    void shouldRejectUpdateWhenProductDoesNotExist() {
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> productService.update(PRODUCT_ID, updateRequest("新名称", null))
        );

        assertEquals(404, exception.getCode());
        assertEquals("商品不存在", exception.getMessage());
        verify(productRepository, never()).save(any());
    }

    @Test
    @DisplayName("更新商品未传单位时保留原有单位")
    void shouldKeepExistingUnitWhenUpdateRequestOmitsUnit() {
        Product existing = Product.builder()
                .id(PRODUCT_ID).name(PRODUCT_NAME).sku(PRODUCT_SKU).unit("台").build();
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(existing));
        when(productRepository.save(existing)).thenReturn(existing);

        ProductResponse response = productService.update(PRODUCT_ID, updateRequest("降噪耳机", null));

        assertEquals("降噪耳机", response.getName());
        assertEquals("台", response.getUnit());
        assertEquals(PRODUCT_SKU, response.getSku());
    }

    private ProductCreateRequest createRequest(String name, String sku, String unit) {
        ProductCreateRequest request = new ProductCreateRequest();
        request.setName(name);
        request.setSku(sku);
        request.setUnit(unit);
        return request;
    }

    private ProductUpdateRequest updateRequest(String name, String unit) {
        ProductUpdateRequest request = new ProductUpdateRequest();
        request.setName(name);
        request.setUnit(unit);
        return request;
    }
}
