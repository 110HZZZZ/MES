package com.mes.posting.lock;

import com.mes.common.api.ApiResponse;
import com.mes.common.api.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Lot 粒度分布式锁模板（D1）：
 * tryLock 等待上限可配置，超时快速返回 409 语义；事务提交后由调用方返回前释放锁。
 */
@Component
@RequiredArgsConstructor
public class LotLockExecutor {

    private static final long LOCK_WAIT_SECONDS = 3;
    private static final long LOCK_LEASE_SECONDS = 10;

    private final RedissonClient redissonClient;

    public ApiResponse<Void> executeWithLotLock(String lotId, Supplier<ApiResponse<Void>> action) {
        RLock lock = redissonClient.getLock("lock:lot:" + lotId);
        boolean acquired = false;
        try {
            acquired = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
            if (!acquired) {
                return ApiResponse.fail(ErrorCode.LOT_LOCK_CONFLICT);
            }
            return action.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ApiResponse.fail(ErrorCode.SYSTEM_ERROR, "获取批次锁被中断");
        } finally {
            if (acquired && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
