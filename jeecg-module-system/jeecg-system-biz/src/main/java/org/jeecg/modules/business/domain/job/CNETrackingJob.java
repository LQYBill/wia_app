package org.jeecg.modules.business.domain.job;

import lombok.extern.slf4j.Slf4j;
import org.jeecg.modules.business.domain.api.cne.CNEClient;
import org.jeecg.modules.business.entity.PlatformOrder;
import org.jeecg.modules.business.mapper.CNETrackingMapper;
import org.jeecg.modules.business.service.impl.CNEParcelService;
import org.quartz.*;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

@Slf4j
@DisallowConcurrentExecution
public class CNETrackingJob implements Job {
    @Autowired
    private CNEClient client;
    @Autowired
    private CNETrackingMapper orders;
    @Autowired
    private CNEParcelService parcels;

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        client.validateConfiguration();
        String after = "";
        int processed = 0, pending = 0, failed = 0;
        while (true) {
            List<PlatformOrder> page = orders.page(after);
            if (page.isEmpty()) break;
            for (PlatformOrder order : page) {
                after = order.getId();
                try {
                    if (processed++ > 0) Thread.sleep(200);
                    if (!sync(order)) pending++;
                } catch (CNEClient.RateLimitException ex) {
                    throw new JobExecutionException("CNE rate limited, deferring remaining orders to next run", ex);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new JobExecutionException("CNE tracking interrupted", ex);
                } catch (Exception ex) {
                    failed++;
                    log.warn("CNE tracking failed for order id={}, type={}", after, ex.getClass().getSimpleName());
                }
            }
        }
        log.info("CNE tracking processed={}, pending={}, failed={}", processed, pending, failed);
    }

    boolean sync(PlatformOrder order) throws IOException, InterruptedException {
        String internal = Objects.toString(order.getInternalTrackingNumber(), "").trim();
        String number = Objects.toString(order.getTrackingNumber(), "").trim();
        if (internal.isEmpty()) internal = number;
        if (number.isEmpty() || CNEClient.isInternal(number)) {
            if (!CNEClient.isInternal(internal) || (!number.isEmpty() && !internal.equalsIgnoreCase(number))) {
                throw new IllegalArgumentException("Invalid or conflicting CNE internal numbers");
            }
            number = client.lastMile(internal);
            if (number == null) return false;
            // Keep the number even if the following tracking call fails.
            if (orders.assignTrackingNumber(order, internal, number) != 1) return false;
            Thread.sleep(200);
        }
        parcels.save(internal, number, client.track(number));
        return true;
    }
}
