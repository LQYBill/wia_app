package org.jeecg.modules.business.domain.job;

import com.alibaba.fastjson.JSONObject;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.Order;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderListRequestBody;
import org.jeecg.modules.business.service.IPlatformOrderMabangService;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MabangJobTest {
    private final List<JSONObject> requests = new ArrayList<>();
    private final IPlatformOrderMabangService service = mock(IPlatformOrderMabangService.class);
    private final Order resend = mock(Order.class);

    private void runJob(String parameter) throws Exception {
        runJob(parameter, false);
    }

    private void runJob(String parameter, boolean scheduled) throws Exception {
        when(resend.isResend()).thenReturn(true);
        MabangJob job = new MabangJob() {
            @Override List<Order> fetchOrders(OrderListRequestBody body) {
                requests.add(body.parameters());
                return "6".equals(body.parameters().getString("status"))
                        ? Collections.singletonList(resend) : Collections.emptyList();
            }
        };
        job.setPlatformOrderMabangService(service);
        JobDataMap data = new JobDataMap();
        if (parameter != null) data.put("parameter", parameter);
        JobExecutionContext context = mock(JobExecutionContext.class);
        if (scheduled) when(context.getTrigger()).thenReturn(mock(CronTrigger.class));
        when(context.getMergedJobDataMap()).thenReturn(data);
        job.execute(context);
    }

    @Test void scheduledSyncUsesStatusSpecificDatesAndPersistsResends() throws Exception {
        runJob(null, true);
        assertEquals(20, requests.size());
        for (JSONObject request : requests) {
            String status = request.getString("status");
            String field = "6".equals(status) ? "createDate" : "5".equals(status) ? "updateTime" : "expressTime";
            assertTrue(request.containsKey(field + "Start"));
            assertTrue(request.containsKey(field + "End"));
        }
        assertEquals(List.of("6", "3", "4", "5"), requests.subList(0, 4).stream()
                .map(request -> request.getString("status")).collect(java.util.stream.Collectors.toList()));
        verify(service, times(5)).saveOrderFromMabang(Collections.singletonList(resend));
    }

    @Test void individualUnshippedStatusesUseCreationTime() throws Exception {
        runJob("{\"status\":[1,2],\"startDateTime\":\"2026-12-09T17:10\",\"endDateTime\":\"2026-12-09T17:30\"}");
        assertEquals(2, requests.size());
        for (JSONObject request : requests) {
            assertEquals("2026-12-09 17:10:00", request.getString("createDateStart"));
            assertEquals("2026-12-09 17:30:00", request.getString("createDateEnd"));
        }
    }

    @Test void scheduledSyncReplacesLegacyPaymentFilterEvenWithExistingParameters() throws Exception {
        runJob("{\"status\":[3,4,5,6],\"dateType\":2,\"override\":true}", true);
        assertTrue(requests.get(0).containsKey("expressTimeStart"));
        assertTrue(requests.get(1).containsKey("expressTimeStart"));
        assertTrue(requests.get(2).containsKey("updateTimeStart"));
        assertTrue(requests.get(3).containsKey("createDateStart"));
        assertTrue(requests.stream().noneMatch(request -> request.containsKey("paidtimeStart")));
    }

    @Test void manualDateTypeOverridesDefaults() throws Exception {
        runJob("{\"dateType\":1}");
        assertEquals(20, requests.size());
        assertTrue(requests.stream().allMatch(request -> request.containsKey("updateTimeStart")));
    }

    @Test void backfillOnlyRequestsThirtyDaysOfUnshippedOrders() throws Exception {
        runJob("{\"status\":[6],\"dateType\":3,\"startDateTime\":\"2026-11-24T10:00\",\"endDateTime\":\"2026-12-24T10:00\"}");
        assertEquals(30, requests.size());
        assertTrue(requests.stream().allMatch(request -> "6".equals(request.getString("status"))));
        assertEquals("2026-11-24 10:00:00", requests.get(29).getString("createDateStart"));
        assertEquals("2026-12-24 10:00:00", requests.get(0).getString("createDateEnd"));
    }
}
