package org.jeecg.modules.business.domain.api.shopify;

import com.alibaba.fastjson.annotation.JSONField;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.math.BigInteger;
import java.util.List;

@Slf4j
@Data
public class FulfillmentOrder {

    @JSONField(deserialize = false)
    private BigInteger id;

    @JsonProperty("order_id")
    private String orderId;

    @JsonProperty("status")
    private String status;

    @JsonProperty("request_status")
    private String requestStatus;

    @JsonProperty("line_items")
    private List<LineItem> lineItems;

    public FulfillmentOrder() {
    }

    public boolean isOpen() {
        return "open".equalsIgnoreCase(status);
    }

    public boolean isFulfilled() {
        return "closed".equalsIgnoreCase(status)
                && !"closed".equalsIgnoreCase(requestStatus)
                && !"cancellation_accepted".equalsIgnoreCase(requestStatus)
                && lineItems != null && !lineItems.isEmpty()
                && lineItems.stream().allMatch(item -> item != null && Integer.valueOf(0).equals(item.getFulfillableQuantity()));
    }

    public boolean isSuccess() {
        return status.equalsIgnoreCase("success");
    }

    @Data
    public static class LineItem {
        @JsonProperty("fulfillable_quantity")
        private Integer fulfillableQuantity;
    }
}
