package org.jeecg.modules.business.controller.admin.shippingInvoice;

import com.alibaba.fastjson.JSONObject;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jeecg.common.api.vo.Result;
import org.jeecg.modules.business.vo.ShippingFeesEstimation;
import org.jeecg.modules.business.vo.ShippingFeesEstimationClient;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class InvoiceBreakdownTest {
    private final InvoiceController controller = new InvoiceController();

    private ShippingFeesEstimation estimate(String owner, String shop, String error) {
        ShippingFeesEstimation row = new ShippingFeesEstimation("CAL", shop, 0, 1,
                error.isEmpty() ? BigDecimal.TEN : BigDecimal.ZERO, "1", error, Collections.emptyList());
        row.setClientId(owner);
        return row;
    }

    @Test
    void preservesOwnerThroughWebSocketAndPostWithoutLookingUpReusedCode() throws Exception {
        String payload = JSONObject.toJSONString(Arrays.asList(
                estimate("current", "a", ""), estimate("current", "b", "missing price")));
        ShippingFeesEstimation[] rows = new ObjectMapper().readValue(payload, ShippingFeesEstimation[].class);
        Result<?> response = controller.getOrdersByClient(Arrays.asList(rows));
        assertTrue(response.isSuccess());
        assertEquals(Collections.singletonList(new ShippingFeesEstimationClient(
                "current", "CAL", 0, 2, BigDecimal.TEN, "1", 1)), response.getResult());
    }

    @Test
    void rejectsTwoOwnersWithTheSameTableKey() {
        Result<?> response = controller.getOrdersByClient(Arrays.asList(
                estimate("old", "a", ""), estimate("current", "b", "")));
        assertFalse(response.isSuccess());
        assertTrue(response.getMessage().contains("CAL"));
    }

    @Test
    void rejectsStalePayloadWithoutOwner() {
        assertFalse(controller.getOrdersByClient(Collections.singletonList(
                estimate(null, "a", ""))).isSuccess());
    }
}
