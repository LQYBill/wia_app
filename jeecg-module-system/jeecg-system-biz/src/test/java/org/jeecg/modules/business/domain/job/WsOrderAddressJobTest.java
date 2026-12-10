package org.jeecg.modules.business.domain.job;

import com.alibaba.fastjson.JSONObject;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ChangeOrderRequestBody;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.Order;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderStatus;
import org.jeecg.modules.business.mapper.LogisticChannelMapper;
import org.jeecg.modules.business.service.EmailService;
import org.junit.jupiter.api.Test;
import org.quartz.JobExecutionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderListRequestBody;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;

class WsOrderAddressJobTest {
    @Test
    void searchesBothStatusesOverTheSameFiveDayWindow() {
        LocalDateTime end = LocalDateTime.of(2027, 1, 2, 14, 23, 45);
        for (OrderStatus status : Arrays.asList(OrderStatus.Pending, OrderStatus.Preparing)) {
            List<OrderListRequestBody> requests = WsOrderAddressJob.recentOrders(status, end);
            assertEquals(5, requests.size());
            DateTimeFormatter format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            LocalDateTime expectedStart = end.minusDays(5);
            for (OrderListRequestBody request : requests) {
                JSONObject params = request.parameters();
                assertEquals(status.getCode(), params.getString("status"));
                assertEquals(expectedStart.format(format), params.getString("updateTimeStart"));
                LocalDateTime until = LocalDateTime.parse(params.getString("updateTimeEnd"), format);
                assertFalse(until.isAfter(expectedStart.plusDays(1)));
                expectedStart = until.plusSeconds(1);
            }
            assertEquals(end.plusSeconds(1), expectedStart);
        }
    }

    @Test
    void sendsOneSummaryForEachEmptyOrInterruptedRun() throws Exception {
        WsOrderAddressJob job = new WsOrderAddressJob();
        LogisticChannelMapper channels = mock(LogisticChannelMapper.class);
        EmailService mail = mock(EmailService.class);
        ReflectionTestUtils.setField(job, "channelMapper", channels);
        ReflectionTestUtils.setField(job, "jdbc", mock(JdbcTemplate.class));
        ReflectionTestUtils.setField(job, "emailService", mail);
        when(channels.listWsChannelNames()).thenReturn(Collections.emptyList()).thenThrow(new IllegalStateException());

        job.execute(null);
        assertThrows(JobExecutionException.class, () -> job.execute(null));
        for (boolean failed : new boolean[]{false, true}) {
            verify(mail).newSendSimpleMessage(eq("service@wia-sourcing.com"), contains(failed ? "异常" : "完成"),
                    eq("wsOrderAddress.ftl"), argThat(model -> Collections.emptySet().equals(model.get("orders"))
                            && Boolean.valueOf(failed).equals(model.get("failed"))));
        }
        verifyNoMoreInteractions(mail);
    }

    @Test
    void retryAfterFailedChannelClearPreservesAddress() {
        String merged = WsOrderAddressJob.mergeAddress(" 10 Main St ", " Apt 4 ");
        assertEquals("10 Main St Apt 4", merged);
        assertEquals(merged, WsOrderAddressJob.mergeAddress(merged, " Apt 4 "));
    }

    @Test
    void emptyMailingAddressUsesAlternateOnlyOnce() {
        String merged = WsOrderAddressJob.mergeAddress(null, " PO Box 12 ");
        assertEquals("PO Box 12", merged);
        assertEquals(merged, WsOrderAddressJob.mergeAddress(merged, "PO Box 12"));
    }

    @Test
    void clearsAlternateInTheAddressChange() {
        JSONObject params = ChangeOrderRequestBody.mergeAlternateAddress("100", "Main St Apt 4").parameters();
        assertEquals(3, params.size());
        assertEquals("100", params.getString("platformOrderId"));
        assertEquals("Main St Apt 4", params.getString("street1"));
        assertEquals("", params.getString("street2"));
    }

    @Test
    void resumesOnlyTheFailedChannelClearWithAnEmptyAlternate() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        WsOrderAddressJob first = spy(new WsOrderAddressJob());
        ReflectionTestUtils.setField(first, "jdbc", db);
        Map<String, String> pending = new HashMap<>();
        Set<String> channels = Collections.singleton("WS1");
        Order order = new Order();
        order.setPlatformOrderId("100");
        order.setLogisticChannelName("WS1");
        order.setAddress("Main St Apt 4");
        order.setAddress2("Apt 4");
        doNothing().when(first).changeAddress("100", "Main St Apt 4");
        doThrow(new IllegalStateException()).when(first).clearChannel("100");
        Set<String> firstChanges = new LinkedHashSet<>();
        assertThrows(IllegalStateException.class, () -> first.updateOrder(order, channels, pending, firstChanges));
        assertEquals(Collections.singleton("100"), firstChanges);
        verify(db).update(startsWith("INSERT"), eq("100"), eq(pending.get("100")));
        verify(first).changeAddress("100", "Main St Apt 4");
        verify(db, never()).update(startsWith("DELETE"), eq("100"));

        WsOrderAddressJob next = spy(new WsOrderAddressJob());
        ReflectionTestUtils.setField(next, "jdbc", db);
        doNothing().when(next).clearChannel("100");
        order.setAddress2("");
        Map<String, String> reloaded = new HashMap<>(pending);
        Set<String> retryChanges = new LinkedHashSet<>();
        assertTrue(next.updateOrder(order, channels, reloaded, retryChanges));
        assertEquals(Collections.singleton("100"), retryChanges);
        verify(next, never()).changeAddress(anyString(), anyString());
        verify(next).clearChannel("100");
        verify(db).update(startsWith("DELETE"), eq("100"));
        assertFalse(next.updateOrder(order, channels, reloaded, retryChanges));
        verify(next, times(1)).clearChannel("100");
    }
}
