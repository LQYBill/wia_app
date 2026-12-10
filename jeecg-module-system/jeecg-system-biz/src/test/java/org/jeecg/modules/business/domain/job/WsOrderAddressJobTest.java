package org.jeecg.modules.business.domain.job;

import com.alibaba.fastjson.JSONObject;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ChangeOrderRequestBody;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.Order;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderStatus;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderListRawStream;
import org.jeecg.modules.business.service.EmailService;
import org.junit.jupiter.api.Test;
import org.quartz.JobExecutionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.time.LocalDateTime;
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
    void searchesBothStatusesByCreationTimeOverTheLast24Hours() {
        LocalDateTime end = LocalDateTime.of(2027, 1, 1, 14, 23, 45);
        for (OrderStatus status : Arrays.asList(OrderStatus.Pending, OrderStatus.Preparing)) {
            JSONObject params = WsOrderAddressJob.recentOrders(status, end).parameters();
            assertEquals(status.getCode(), params.getString("status"));
            assertEquals("2026-12-31 14:23:45", params.getString("createDateStart"));
            assertEquals("2027-01-01 14:23:45", params.getString("createDateEnd"));
            assertFalse(params.containsKey("updateTimeStart"));
            assertFalse(params.containsKey("platformOrderIds"));
        }
    }

    @Test
    void skipsSummaryWhenNoOrderWasModifiedAndStillReportsJobFailure() throws Exception {
        WsOrderAddressJob job = spy(new WsOrderAddressJob());
        EmailService mail = mock(EmailService.class);
        ReflectionTestUtils.setField(job, "jdbc", mock(JdbcTemplate.class));
        ReflectionTestUtils.setField(job, "emailService", mail);
        OrderListRawStream empty = mock(OrderListRawStream.class);
        doReturn(empty, empty).doThrow(new IllegalStateException()).when(job).orderPages(any(OrderListRequestBody.class));

        job.execute(null);
        assertThrows(JobExecutionException.class, () -> job.execute(null));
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
    void mergesAddressWithoutAChannelOrChannelRetry() {
        WsOrderAddressJob job = spy(new WsOrderAddressJob());
        JdbcTemplate db = mock(JdbcTemplate.class);
        ReflectionTestUtils.setField(job, "jdbc", db);
        Order order = new Order();
        order.setPlatformOrderId("101");
        order.setAddress("Main St");
        Map<String, String> pending = new HashMap<>();
        Set<String> modified = new LinkedHashSet<>();
        doNothing().when(job).changeAddress("101", "Main St Apt 4");
        for (String channel : Arrays.asList(null, "", "  ")) {
            order.setLogisticChannelName(channel);
            order.setAddress2("Apt 4");
            modified.clear();
            assertTrue(job.updateOrder(order, pending, modified));
            assertEquals(Collections.singleton("101"), modified);
            order.setAddress2("");
            assertFalse(job.updateOrder(order, pending, modified));
        }
        verify(job, times(3)).changeAddress("101", "Main St Apt 4");
        verify(job, never()).clearChannel(anyString());
        verifyNoMoreInteractions(db);
    }

    @Test
    void resumesOnlyTheFailedChannelClearWithAnEmptyAlternate() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        WsOrderAddressJob first = spy(new WsOrderAddressJob());
        ReflectionTestUtils.setField(first, "jdbc", db);
        Map<String, String> pending = new HashMap<>();
        Order order = new Order();
        order.setPlatformOrderId("100");
        order.setLogisticChannelName("Other carrier");
        order.setAddress("Main St Apt 4");
        order.setAddress2("Apt 4");
        doNothing().when(first).changeAddress("100", "Main St Apt 4");
        doThrow(new IllegalStateException()).when(first).clearChannel("100");
        Set<String> firstChanges = new LinkedHashSet<>();
        assertThrows(IllegalStateException.class, () -> first.updateOrder(order, pending, firstChanges));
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
        assertTrue(next.updateOrder(order, reloaded, retryChanges));
        assertEquals(Collections.singleton("100"), retryChanges);
        verify(next, never()).changeAddress(anyString(), anyString());
        verify(next).clearChannel("100");
        verify(db).update(startsWith("DELETE"), eq("100"));
        assertFalse(next.updateOrder(order, reloaded, retryChanges));
        verify(next, times(1)).clearChannel("100");
    }
}
