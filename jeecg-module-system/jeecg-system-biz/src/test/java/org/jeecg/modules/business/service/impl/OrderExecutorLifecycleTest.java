package org.jeecg.modules.business.service.impl;

import org.jeecg.modules.business.service.IPlatformOrderService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderExecutorLifecycleTest {
    @Test
    void closesOwnedPoolAfterLookupFailure() throws Exception {
        PlatformOrderMabangServiceImpl service = spy(new PlatformOrderMabangServiceImpl());
        IPlatformOrderService orders = mock(IPlatformOrderService.class);
        when(orders.getPlatformOrderIdsByInvoiceNumber("test")).thenReturn(Collections.singletonList("1"));
        ReflectionTestUtils.setField(service, "platformOrderService", orders);
        AtomicReference<ExecutorService> pool = new AtomicReference<>();
        IllegalStateException failure = new IllegalStateException("lookup failed");
        doAnswer(call -> {
            ExecutorService executor = call.getArgument(1);
            pool.set(executor);
            executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            throw failure;
        }).when(service).getOrdersFromMabang(anyList(), any(ExecutorService.class));

        try {
            assertSame(failure, assertThrows(IllegalStateException.class, () -> service.deleteOrderRemark("test")));
            assertTrue(pool.get().isShutdown());
            assertTrue(pool.get().awaitTermination(5, TimeUnit.SECONDS));
        } finally {
            if (pool.get() != null) pool.get().shutdownNow();
        }
    }

    @Test
    void lookupLeavesCallerOwnedPoolAvailableForLaterSteps() throws Exception {
        PlatformOrderMabangServiceImpl service = new PlatformOrderMabangServiceImpl();
        ExecutorService pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            service.getOrdersFromMabang(Collections.emptyList(), pool);
            assertTrue(pool.submit(() -> true).get(5, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }
}
