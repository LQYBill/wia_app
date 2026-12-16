package org.jeecg.modules.business.domain.job;

import org.jeecg.modules.business.service.IPlatformOrderMabangService;
import org.jeecg.modules.business.service.IPlatformOrderService;
import org.junit.jupiter.api.Test;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RemoveVirtualProductJobTest {
    @Test
    void releasesWorkersAfterSuccessfulRun() throws Exception {
        verifyWorkerCleanup(false);
    }

    @Test
    void releasesWorkersWhenOrderLookupFails() throws Exception {
        verifyWorkerCleanup(true);
    }

    private void verifyWorkerCleanup(boolean fail) throws Exception {
        RemoveVirtualProductJob job = new RemoveVirtualProductJob();
        JobExecutionContext context = mock(JobExecutionContext.class);
        when(context.getMergedJobDataMap()).thenReturn(new JobDataMap());
        IPlatformOrderMabangService mabang = mock(IPlatformOrderMabangService.class);
        ReflectionTestUtils.setField(job, "platformOrderService", mock(IPlatformOrderService.class));
        ReflectionTestUtils.setField(job, "platformOrderMabangService", mabang);
        AtomicReference<ExecutorService> pool = new AtomicReference<>();
        IllegalStateException failure = new IllegalStateException("lookup failed");
        when(mabang.getOrdersFromMabang(anyList(), any(ExecutorService.class))).thenAnswer(call -> {
            ExecutorService executor = call.getArgument(1);
            pool.set(executor);
            executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            if (fail) throw failure;
            return Collections.emptyList();
        });

        try {
            if (fail) {
                assertSame(failure, assertThrows(IllegalStateException.class, () -> job.execute(context)));
            } else {
                job.execute(context);
            }
            assertNotNull(pool.get());
            assertTrue(pool.get().isShutdown());
            assertTrue(pool.get().awaitTermination(5, TimeUnit.SECONDS));
        } finally {
            if (pool.get() != null) pool.get().shutdownNow();
        }
    }
}
