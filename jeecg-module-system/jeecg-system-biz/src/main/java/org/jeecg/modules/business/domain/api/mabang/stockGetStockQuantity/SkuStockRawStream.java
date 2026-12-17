package org.jeecg.modules.business.domain.api.mabang.stockGetStockQuantity;

import static org.jeecg.modules.business.domain.api.mabang.Request.REQUEST_DETAIL;

import org.jeecg.modules.business.domain.api.mabang.getorderlist.NetworkDataStream;

import java.util.NoSuchElementException;

/**
 * This stream control reception of the response of the mabang order list API
 */
public class SkuStockRawStream implements NetworkDataStream<SkuStockResponse> {
    /**
     * Instance's current request.
     */
    private final SkuStockRequestBody toSend;
    /**
     * Response of last request.
     */
    private SkuStockResponse currentResponse;

    private boolean began;

    public SkuStockRawStream(SkuStockRequestBody firstBody) {
        this.toSend = firstBody;
        this.currentResponse = null;
        began = false;
    }

    @Override
    public SkuStockResponse attempt() {
        REQUEST_DETAIL.debug("Begin the first request");
        this.currentResponse = new SkuStockRequest(toSend).send();
        if (currentResponse.getData().isEmpty()) {
            return null;
        }
        began = true;
        toSend.nextPage();
        return currentResponse;
    }

    /**
     * Check whether there are still order left, network communication is done here.
     *
     * @return true if there are, otherwise false.
     */
    @Override
    public boolean hasNext() {
        if (!began) {
            throw new IllegalStateException("Calling hasNext before begin");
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
     */
    @Override
    public SkuStockResponse next() {
        if (!hasNext())
            throw new NoSuchElementException();

        REQUEST_DETAIL.debug("Sending request for page {}/{}.", toSend.getPage(), toSend.getTotal() == null ? "?" : toSend.getTotalPages());
        this.currentResponse = new SkuStockRequest(toSend).send();
        toSend.nextPage();
        return this.currentResponse;
    }
}
