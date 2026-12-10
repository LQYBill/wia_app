package org.jeecg.modules.business.domain.api.mabang.getorderlist;

/**
 * This class represents error that is returned by target get-order-list API
 * Message will contain error details.
 */
public class OrderListRequestErrorException extends RuntimeException {
    private final String responseCode;

    public OrderListRequestErrorException(String msg) {
        this(null, msg);
    }

    public OrderListRequestErrorException(String responseCode, String msg) {
        super(msg);
        this.responseCode = responseCode;
    }

    public String getResponseCode() {
        return responseCode;
    }
}
