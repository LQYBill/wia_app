package org.jeecg.modules.business.domain.job;

import org.codehaus.jettison.json.JSONObject;
import org.jeecg.modules.business.service.IPlatformOrderMabangService;
import org.jeecg.modules.business.service.IPlatformOrderService;
import org.junit.jupiter.api.Test;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArchiveOrderJobTest {
    private final IPlatformOrderMabangService sync = mock(IPlatformOrderMabangService.class);
    private final JobExecutionContext context = mock(JobExecutionContext.class);
    private final AtomicInteger calls = new AtomicInteger();
    private final ArchiveOrderJob job = new ArchiveOrderJob() {
        @Override
        String archive(String id) {
            calls.incrementAndGet();
            return "50".equals(id) ? null : id;
        }
    };

    private List<String> configure() {
        List<String> ids = IntStream.range(0, 205).mapToObj(String::valueOf).collect(Collectors.toList());
        IPlatformOrderService orders = mock(IPlatformOrderService.class);
        when(orders.fetchInvoicedShippedOrdersForArchiving(any(), any(), anyList(), isNull())).thenReturn(ids);
        when(context.getMergedJobDataMap()).thenReturn(new JobDataMap());
        ReflectionTestUtils.setField(job, "platformOrderService", orders);
        ReflectionTestUtils.setField(job, "platformOrderMabangService", sync);
        return ids;
    }

    @Test
    void concurrentResultsAreCollectedOnceInInputOrder() throws Exception {
        List<String> expected = new ArrayList<>(configure());
        expected.remove("50");
        when(sync.syncOrdersFromMabang(anyList())).thenAnswer(call -> {
            List<String> ids = call.getArgument(0);
            return new JSONObject().put("synced_order_ids", ids);
        });
        job.execute(context);
        assertEquals(205, calls.get());
        verify(sync).syncOrdersFromMabang(expected.subList(0, 199));
        verify(sync).syncOrdersFromMabang(expected.subList(199, 204));
        verifyNoMoreInteractions(sync);
    }

    @Test
    void incompleteReadbackReportsMissingOrdersBeforeNextBatch() throws Exception {
        List<String> ids = new ArrayList<>(configure().subList(0, 200));
        ids.remove("50");
        ids.remove("123");
        when(sync.syncOrdersFromMabang(anyList())).thenReturn(new JSONObject().put("synced_order_ids", ids));
        JobExecutionException error = assertThrows(JobExecutionException.class, () -> job.execute(context));
        assertTrue(error.getMessage().contains("[123]"));
        assertEquals(200, calls.get());
    }

    @Test
    void databaseFailureStopsFurtherArchiveRequests() throws Exception {
        configure();
        RuntimeException failure = new IllegalStateException("write failed");
        when(sync.syncOrdersFromMabang(anyList())).thenThrow(failure);
        assertSame(failure, assertThrows(JobExecutionException.class, () -> job.execute(context)).getCause());
        assertEquals(200, calls.get());
        verify(sync).syncOrdersFromMabang(anyList());
    }
}
