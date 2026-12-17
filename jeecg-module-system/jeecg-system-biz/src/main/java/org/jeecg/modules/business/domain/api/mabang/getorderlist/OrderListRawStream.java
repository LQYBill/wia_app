package org.jeecg.modules.business.domain.api.mabang.getorderlist;

import static org.jeecg.modules.business.domain.api.mabang.Request.REQUEST_DETAIL;


import java.util.NoSuchElementException;
import java.util.function.Function;

/**
 * This stream control reception of the response of the mabang order list API
 */
public class OrderListRawStream implements NetworkDataStream<OrderListResponse> {
    /**
     * Instance's current request.
     */
    private final OrderListRequestBody toSend;
    private final Function<OrderListRequestBody, OrderListResponse> fetchPage;
    /**
     * Response of last request.
     */
    private OrderListResponse currentResponse;

    private boolean began;

    public OrderListRawStream(OrderListRequestBody firstBody) {
        this(firstBody, body -> new OrderListRequest(body).send());
    }

    public OrderListRawStream(OrderListRequestBody firstBody,
                              Function<OrderListRequestBody, OrderListResponse> fetchPage) {
        this.toSend = firstBody;
        this.fetchPage = fetchPage;
        this.currentResponse = null;
        began = false;
    }

    @Override
    public OrderListResponse attempt() {
        REQUEST_DETAIL.debug("Begin the first request");
        this.currentResponse = fetchPage.apply(toSend);
        if (currentResponse.getDataCount() == 0) {
            return null;
        }
        toSend.setCursor(currentResponse.getNextCursor());
        toSend.nextPage();
        began = true;
        return currentResponse;
    }

    /**
     * Check whether there are still order left, network communication is done here.
     *
     * @return true if there are, otherwise false.
     */
    @Override
    public boolean hasNext() throws OrderListRequestErrorException {
        if (!began) {
            throw new IllegalStateException("Calling hasNext before begin");
        }
        // still has page left, true
        if (currentResponse.getHasNext()) {
            REQUEST_DETAIL.debug("page: {}, has next", toSend.getPage());
            return true;
        }
        // no page left, false
        REQUEST_DETAIL.debug("No page left, end");
        return false;
    }

    /**
     * Get next Order.
     *
     * @return next order.
     * @throws NoSuchElementException         if data is already empty.
     * @throws OrderListRequestErrorException if request format is not valid.
     */
    @Override
    public OrderListResponse next() throws OrderListRequestErrorException {
        if (!hasNext())
            throw new NoSuchElementException();

        REQUEST_DETAIL.debug("Sending request for page {}.", toSend.getPage());
        this.currentResponse = fetchPage.apply(toSend);
        toSend.setCursor(currentResponse.getNextCursor());
        toSend.nextPage();
        return this.currentResponse;
    }
}
