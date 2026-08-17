package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.config.WmsRedisProperties;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("出库库存分布式锁协调层")
class OutboundOrderLockServiceTest {

    private static final long PRODUCT_ONE_ID = 1L;
    private static final long PRODUCT_TWO_ID = 2L;
    private static final String LOCK_NAME_PRODUCT_ONE = "wms:lock:inventory:1:WH-A-01-02";
    private static final String LOCK_NAME_PRODUCT_TWO = "wms:lock:inventory:2:WH-B-01-01";
    private static final Duration LOCK_WAIT_TIME = Duration.ofSeconds(2);
    private static final Duration FIRST_LOCK_WAIT_DELAY = Duration.ofMillis(50);
    private static final String LOCK_BUSY_MESSAGE = "库存操作繁忙，请稍后重试";

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private OutboundOrderService outboundOrderService;
    @Mock
    private RLock lockOnProductOne;
    @Mock
    private RLock lockOnProductTwo;

    private OutboundOrderLockService lockService;

    @BeforeEach
    void setUp() {
        lockService = newLockService(LOCK_WAIT_TIME);
    }

    @Test
    @DisplayName("同一商品库位的重复明细只加一次锁，按锁名排序加锁并在事务返回后反序解锁")
    void shouldAcquireDistinctLocksInStableOrderAndUnlockAfterTransactionReturns() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(PRODUCT_TWO_ID, "wh-b-01-01"),
                item(PRODUCT_ONE_ID, "WH-A-01-02"),
                item(PRODUCT_TWO_ID, "WH-B-01-01")
        );
        OutboundOrderResponse expected = OutboundOrderResponse.builder()
                .id(10L).orderNo("OUT-20260817-001").build();
        stubBothLocksAcquired();
        stubBothLocksHeldByCurrentThread();
        when(outboundOrderService.createOutboundOrder(request)).thenReturn(expected);

        OutboundOrderResponse actual = lockService.createOutboundOrder(request);

        assertEquals(expected, actual);
        InOrder order = inOrder(redissonClient, lockOnProductOne, lockOnProductTwo,
                outboundOrderService);
        order.verify(redissonClient).getLock(LOCK_NAME_PRODUCT_ONE);
        order.verify(lockOnProductOne).tryLock(anyLong(), eq(TimeUnit.NANOSECONDS));
        order.verify(redissonClient).getLock(LOCK_NAME_PRODUCT_TWO);
        order.verify(lockOnProductTwo).tryLock(anyLong(), eq(TimeUnit.NANOSECONDS));
        order.verify(outboundOrderService).createOutboundOrder(request);
        order.verify(lockOnProductTwo).unlock();
        order.verify(lockOnProductOne).unlock();

        // InOrder 允许跳过中间调用，重复明细导致的多余加锁只能靠调用次数发现。
        verify(redissonClient, times(1)).getLock(LOCK_NAME_PRODUCT_TWO);
        verify(lockOnProductTwo, times(1)).tryLock(anyLong(), eq(TimeUnit.NANOSECONDS));
        verify(lockOnProductTwo, times(1)).unlock();
        verifyNoMoreInteractions(redissonClient);
    }

    @Test
    @DisplayName("多行明细共用一份等待预算，后一把锁只能使用扣除耗时后的剩余时间")
    void shouldShareSingleWaitBudgetAcrossLocks() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(PRODUCT_ONE_ID, "WH-A-01-02"),
                item(PRODUCT_TWO_ID, "WH-B-01-01")
        );
        when(redissonClient.getLock(LOCK_NAME_PRODUCT_ONE)).thenReturn(lockOnProductOne);
        when(redissonClient.getLock(LOCK_NAME_PRODUCT_TWO)).thenReturn(lockOnProductTwo);
        // 让第一把锁的等待耗时可观测，否则无法区分“剩余预算”和“每把锁重新计时”。
        when(lockOnProductOne.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS)))
                .thenAnswer(invocation -> {
                    Thread.sleep(FIRST_LOCK_WAIT_DELAY.toMillis());
                    return true;
                });
        when(lockOnProductTwo.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(true);
        stubBothLocksHeldByCurrentThread();
        when(outboundOrderService.createOutboundOrder(request))
                .thenReturn(OutboundOrderResponse.builder().id(10L).build());

        lockService.createOutboundOrder(request);

        long budgetNanos = LOCK_WAIT_TIME.toNanos();
        long firstWaitNanos = capturedWaitNanos(lockOnProductOne);
        long secondWaitNanos = capturedWaitNanos(lockOnProductTwo);
        // 允许一半的时钟误差，避免在慢机器或粗粒度时钟上不稳定。
        long consumedNanos = FIRST_LOCK_WAIT_DELAY.toNanos() / 2;
        assertTrue(firstWaitNanos > 0 && firstWaitNanos <= budgetNanos,
                () -> "第一把锁的等待时间应落在 (0, " + budgetNanos + "] 内，实际为 " + firstWaitNanos);
        assertTrue(secondWaitNanos <= firstWaitNanos - consumedNanos,
                () -> "第二把锁应扣除第一把锁的等待耗时，实际等待 " + secondWaitNanos
                        + "，第一把锁为 " + firstWaitNanos);
    }

    @Test
    @DisplayName("等待预算耗尽时直接拒绝，不再尝试加锁也不进入事务")
    void shouldRejectWithoutAcquiringAnyLockWhenWaitBudgetIsExhausted() {
        OutboundOrderLockService zeroWaitLockService = newLockService(Duration.ZERO);
        OutboundOrderCreateRequest request = request(item(PRODUCT_ONE_ID, "WH-A-01-02"));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> zeroWaitLockService.createOutboundOrder(request));

        assertEquals(429, exception.getCode());
        assertEquals(LOCK_BUSY_MESSAGE, exception.getMessage());
        verifyNoInteractions(redissonClient, outboundOrderService);
    }

    @Test
    @DisplayName("后续锁获取超时时释放已持有的锁，并且不进入数据库事务")
    void shouldReleaseAcquiredLocksWhenAnotherLockTimesOut() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(PRODUCT_ONE_ID, "WH-A-01-02"),
                item(PRODUCT_TWO_ID, "WH-B-01-01")
        );
        when(redissonClient.getLock(LOCK_NAME_PRODUCT_ONE)).thenReturn(lockOnProductOne);
        when(redissonClient.getLock(LOCK_NAME_PRODUCT_TWO)).thenReturn(lockOnProductTwo);
        when(lockOnProductOne.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(true);
        when(lockOnProductTwo.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(false);
        when(lockOnProductOne.isHeldByCurrentThread()).thenReturn(true);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> lockService.createOutboundOrder(request));

        assertEquals(429, exception.getCode());
        assertEquals(LOCK_BUSY_MESSAGE, exception.getMessage());
        verify(outboundOrderService, never()).createOutboundOrder(any());
        verify(lockOnProductOne, times(1)).unlock();
        verify(lockOnProductTwo, never()).unlock();
    }

    @Test
    @DisplayName("事务方法抛出业务异常时原样向上抛出，并释放全部已持有的锁")
    void shouldReleaseAllLocksWhenTransactionThrows() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(PRODUCT_ONE_ID, "WH-A-01-02"),
                item(PRODUCT_TWO_ID, "WH-B-01-01")
        );
        BusinessException stockShortage = new BusinessException(409, "第1行库存不足");
        stubBothLocksAcquired();
        stubBothLocksHeldByCurrentThread();
        when(outboundOrderService.createOutboundOrder(request)).thenThrow(stockShortage);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> lockService.createOutboundOrder(request));

        assertSame(stockShortage, exception);
        InOrder order = inOrder(lockOnProductOne, lockOnProductTwo);
        order.verify(lockOnProductTwo).unlock();
        order.verify(lockOnProductOne).unlock();
    }

    @Test
    @DisplayName("锁已不属于当前线程时不再解锁，避免释放其他请求持有的锁")
    void shouldNotUnlockWhenLockIsNoLongerHeldByCurrentThread() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(PRODUCT_ONE_ID, "WH-A-01-02"),
                item(PRODUCT_TWO_ID, "WH-B-01-01")
        );
        stubBothLocksAcquired();
        when(lockOnProductOne.isHeldByCurrentThread()).thenReturn(false);
        when(lockOnProductTwo.isHeldByCurrentThread()).thenReturn(false);
        when(outboundOrderService.createOutboundOrder(request))
                .thenReturn(OutboundOrderResponse.builder().id(10L).build());

        lockService.createOutboundOrder(request);

        verify(lockOnProductOne, never()).unlock();
        verify(lockOnProductTwo, never()).unlock();
    }

    @Test
    @DisplayName("解锁失败不影响已提交的出库单，剩余锁仍会继续释放")
    void shouldReturnResponseWhenUnlockFails() throws Exception {
        OutboundOrderCreateRequest request = request(
                item(PRODUCT_ONE_ID, "WH-A-01-02"),
                item(PRODUCT_TWO_ID, "WH-B-01-01")
        );
        OutboundOrderResponse expected = OutboundOrderResponse.builder()
                .id(10L).orderNo("OUT-20260817-001").build();
        stubBothLocksAcquired();
        stubBothLocksHeldByCurrentThread();
        when(outboundOrderService.createOutboundOrder(request)).thenReturn(expected);
        doThrow(new IllegalMonitorStateException("Redis 连接中断"))
                .when(lockOnProductTwo).unlock();

        OutboundOrderResponse actual = lockService.createOutboundOrder(request);

        assertEquals(expected, actual);
        verify(lockOnProductOne).unlock();
    }

    private OutboundOrderLockService newLockService(Duration lockWaitTime) {
        WmsRedisProperties properties = new WmsRedisProperties();
        properties.setLockWaitTime(lockWaitTime);
        return new OutboundOrderLockService(redissonClient, outboundOrderService, properties);
    }

    private void stubBothLocksAcquired() throws InterruptedException {
        when(redissonClient.getLock(LOCK_NAME_PRODUCT_ONE)).thenReturn(lockOnProductOne);
        when(redissonClient.getLock(LOCK_NAME_PRODUCT_TWO)).thenReturn(lockOnProductTwo);
        when(lockOnProductOne.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(true);
        when(lockOnProductTwo.tryLock(anyLong(), eq(TimeUnit.NANOSECONDS))).thenReturn(true);
    }

    private void stubBothLocksHeldByCurrentThread() {
        when(lockOnProductOne.isHeldByCurrentThread()).thenReturn(true);
        when(lockOnProductTwo.isHeldByCurrentThread()).thenReturn(true);
    }

    private long capturedWaitNanos(RLock lock) throws InterruptedException {
        ArgumentCaptor<Long> waitCaptor = ArgumentCaptor.forClass(Long.class);
        verify(lock).tryLock(waitCaptor.capture(), eq(TimeUnit.NANOSECONDS));
        return waitCaptor.getValue();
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
