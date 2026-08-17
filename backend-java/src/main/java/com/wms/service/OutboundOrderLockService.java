package com.wms.service;

import com.wms.common.BusinessException;
import com.wms.config.WmsRedisProperties;
import com.wms.dto.OutboundOrderCreateRequest;
import com.wms.dto.OutboundOrderResponse;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 出库库存锁协调层。
 *
 * <p>本类不启用数据库事务。它先获得全部 Redis 锁，再调用另一个 Spring Bean
 * 上的事务方法；事务方法提交并返回后，finally 才释放锁。</p>
 */
@Slf4j
@Service
public class OutboundOrderLockService {

    private static final String LOCK_PREFIX = "wms:lock:inventory:";

    private final RedissonClient redissonClient;
    private final OutboundOrderService outboundOrderService;
    private final long lockWaitMillis;

    public OutboundOrderLockService(RedissonClient redissonClient,
                                    OutboundOrderService outboundOrderService,
                                    WmsRedisProperties properties) {
        this.redissonClient = redissonClient;
        this.outboundOrderService = outboundOrderService;
        this.lockWaitMillis = properties.getLockWaitTime().toMillis();
    }

    public OutboundOrderResponse createOutboundOrder(OutboundOrderCreateRequest request) {
        List<String> lockNames = buildOrderedLockNames(request);
        List<RLock> acquiredLocks = new ArrayList<>(lockNames.size());
        // 多行订单共用一个总等待预算，避免 100 行明细最坏等待 100 * lockWaitMillis。
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(lockWaitMillis);

        try {
            for (String lockName : lockNames) {
                long remainingNanos = deadline - System.nanoTime();
                if (remainingNanos <= 0) {
                    throw lockBusyException();
                }

                RLock lock = redissonClient.getLock(lockName);
                // 只指定等待时间、不指定 leaseTime，让 Redisson watchdog 在事务执行期间自动续期。
                boolean acquired = lock.tryLock(remainingNanos, TimeUnit.NANOSECONDS);
                if (!acquired) {
                    throw lockBusyException();
                }
                acquiredLocks.add(lock);
            }

            // OutboundOrderService 是独立 Bean，方法返回时数据库事务已经提交或回滚。
            return outboundOrderService.createOutboundOrder(request);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new BusinessException(429, "库存操作繁忙，请稍后重试");
        } finally {
            unlockInReverseOrder(acquiredLocks);
        }
    }

    private List<String> buildOrderedLockNames(OutboundOrderCreateRequest request) {
        return request.getItems().stream()
                .map(item -> LOCK_PREFIX + item.getProductId() + ":"
                        + item.getLocationCode().trim().toUpperCase(Locale.ROOT))
                // 同一商品和库位即使出现多行也只加一次锁；固定排序保证所有请求加锁顺序一致。
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private BusinessException lockBusyException() {
        return new BusinessException(429, "库存操作繁忙，请稍后重试");
    }

    private void unlockInReverseOrder(List<RLock> acquiredLocks) {
        // 与加锁顺序相反释放，缩短后获取锁的持有时间，也便于部分加锁失败时统一清理。
        for (int index = acquiredLocks.size() - 1; index >= 0; index--) {
            RLock lock = acquiredLocks.get(index);
            try {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            } catch (RuntimeException exception) {
                // 业务事务此时已经完成，不能因解锁异常向客户端谎报订单失败。
                log.error("释放出库库存分布式锁失败: lockName={}", lock.getName(), exception);
            }
        }
    }
}
