package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.config.WmsRedisProperties;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboundOrderLockServiceTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private OutboundOrderService outboundOrderService;
    @Mock
    private RLock firstLock;
    @Mock
    private RLock secondLock;

    private OutboundOrderLockService lockService;

    @BeforeEach
    void setUp() {
        WmsRedisProperties properties = new WmsRedisProperties();
        properties.setLockWaitTime(Duration.ofSeconds(2));
        lockService = new OutboundOrderLockService(
                redissonClient, outboundOrderService, properties);
    }

    @Test
    void shouldAcquireLocksInStableOrderAndUnlockAfterTransactionReturns() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(2L, "wh-b-01-01"),
                item(1L, "WH-A-01-02"),
                item(2L, "WH-B-01-01")
        );
        OutboundOrderResponse expected = OutboundOrderResponse.builder()
                .id(10L).orderNo("OUT-20260817-001").build();

        when(redissonClient.getLock("wms:lock:inventory:1:WH-A-01-02"))
                .thenReturn(firstLock);
        when(redissonClient.getLock("wms:lock:inventory:2:WH-B-01-01"))
                .thenReturn(secondLock);
        when(firstLock.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(true);
        when(secondLock.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(true);
        when(firstLock.isHeldByCurrentThread()).thenReturn(true);
        when(secondLock.isHeldByCurrentThread()).thenReturn(true);
        when(outboundOrderService.createOutboundOrder(request)).thenReturn(expected);

        OutboundOrderResponse actual = lockService.createOutboundOrder(request);

        assertEquals(expected, actual);
        InOrder order = inOrder(redissonClient, firstLock, secondLock, outboundOrderService);
        order.verify(redissonClient).getLock("wms:lock:inventory:1:WH-A-01-02");
        order.verify(firstLock).tryLock(anyLong(), eq(TimeUnit.NANOSECONDS));
        order.verify(redissonClient).getLock("wms:lock:inventory:2:WH-B-01-01");
        order.verify(secondLock).tryLock(anyLong(), eq(TimeUnit.NANOSECONDS));
        order.verify(outboundOrderService).createOutboundOrder(request);
        order.verify(secondLock).isHeldByCurrentThread();
        order.verify(secondLock).unlock();
        order.verify(firstLock).isHeldByCurrentThread();
        order.verify(firstLock).unlock();
    }

    @Test
    void shouldReleaseAcquiredLocksWhenAnotherLockTimesOut() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(1L, "WH-A-01-02"),
                item(2L, "WH-B-01-01")
        );
        when(redissonClient.getLock("wms:lock:inventory:1:WH-A-01-02"))
                .thenReturn(firstLock);
        when(redissonClient.getLock("wms:lock:inventory:2:WH-B-01-01"))
                .thenReturn(secondLock);
        when(firstLock.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(true);
        when(secondLock.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(false);
        when(firstLock.isHeldByCurrentThread()).thenReturn(true);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> lockService.createOutboundOrder(request));

        assertEquals(429, exception.getCode());
        verify(outboundOrderService, never()).createOutboundOrder(request);
        verify(firstLock).unlock();
        verify(secondLock, never()).unlock();
    }

    private OutboundOrderCreateRequest request(
            OutboundOrderCreateRequest.OutboundItemRequest... items) {
        OutboundOrderCreateRequest request = new OutboundOrderCreateRequest();
        request.setCustomerName("客户X");
        request.setItems(List.of(items));
        return request;
    }

    private OutboundOrderCreateRequest.OutboundItemRequest item(
            Long productId, String locationCode) {
        OutboundOrderCreateRequest.OutboundItemRequest item =
                new OutboundOrderCreateRequest.OutboundItemRequest();
        item.setProductId(productId);
        item.setLocationCode(locationCode);
        item.setQuantity(1L);
        return item;
    }
}
