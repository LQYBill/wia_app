package org.jeecg.modules.business.domain.job;

import com.alibaba.fastjson.JSONObject;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ChangeOrderRequestBody;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.Order;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;

class WsOrderAddressJobTest {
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
        assertThrows(IllegalStateException.class, () -> first.updateOrder(order, channels, pending));
        verify(db).update(startsWith("INSERT"), eq("100"), eq(pending.get("100")));
        verify(first).changeAddress("100", "Main St Apt 4");
        verify(db, never()).update(startsWith("DELETE"), eq("100"));

        WsOrderAddressJob next = spy(new WsOrderAddressJob());
        ReflectionTestUtils.setField(next, "jdbc", db);
        doNothing().when(next).clearChannel("100");
        order.setAddress2("");
        Map<String, String> reloaded = new HashMap<>(pending);
        assertTrue(next.updateOrder(order, channels, reloaded));
        verify(next, never()).changeAddress(anyString(), anyString());
        verify(next).clearChannel("100");
        verify(db).update(startsWith("DELETE"), eq("100"));
        assertFalse(next.updateOrder(order, channels, reloaded));
        verify(next, times(1)).clearChannel("100");
    }
}
