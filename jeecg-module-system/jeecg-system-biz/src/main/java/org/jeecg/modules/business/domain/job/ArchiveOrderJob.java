package org.jeecg.modules.business.domain.job;

import com.google.common.collect.Lists;
import lombok.extern.slf4j.Slf4j;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONException;
import org.codehaus.jettison.json.JSONObject;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ArchiveOrderRequest;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ArchiveOrderRequestBody;
import org.jeecg.modules.business.service.IPlatformOrderMabangService;
import org.jeecg.modules.business.service.IPlatformOrderService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@DisallowConcurrentExecution
public class ArchiveOrderJob implements Job {

    private static final Integer DEFAULT_NUMBER_OF_DAYS = 5;

    private static final List<String> DEFAULT_EXCLUDED_SHOPS = Arrays.asList("JCH3", "JCH4", "JCH5", "FB2");
    private static final Integer DEFAULT_NUMBER_OF_THREADS = 10;
    private static final Integer MABANG_API_RATE_LIMIT_PER_MINUTE = 300;

    @Autowired
    private IPlatformOrderService platformOrderService;
    @Autowired
    private IPlatformOrderMabangService platformOrderMabangService;

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        LocalDateTime endDateTime = LocalDateTime.now(ZoneId.of(ZoneId.SHORT_IDS.get("CTT")));
        LocalDateTime startDateTime = endDateTime.minusDays(DEFAULT_NUMBER_OF_DAYS);
        String excludedTrackingNumbersRegex = null;
        List<String> excludedShops = DEFAULT_EXCLUDED_SHOPS;
        JobDataMap jobDataMap = context.getMergedJobDataMap();
        String parameter = ((String) jobDataMap.get("parameter"));
        if (parameter != null) {
            try {
                JSONObject jsonObject = new JSONObject(parameter);
                if (!jsonObject.isNull("startDateTime")) {
                    String startDateStr = jsonObject.getString("startDateTime");
                    startDateTime = LocalDateTime.parse(startDateStr);
                }
                if (!jsonObject.isNull("endDateTime")) {
                    String endDateStr = jsonObject.getString("endDateTime");
                    endDateTime = LocalDateTime.parse(endDateStr);
                }
                if (!jsonObject.isNull("excludedTrackingNumbersRegex")) {
                     excludedTrackingNumbersRegex = jsonObject.getString("excludedTrackingNumbersRegex");
                }
                if (!jsonObject.isNull("excludedShops")) {
                    JSONArray shopsArray = jsonObject.getJSONArray("excludedShops");
                    List<String> shopList = new ArrayList<>();
                    for (int i = 0; i < shopsArray.length(); i++) {
                        shopList.add(shopsArray.getString(i));
                    }
                    excludedShops = shopList;
                }
            } catch (JSONException e) {
                log.error("Error while parsing parameter as JSON, falling back to default parameters.");
            }
        }

        if (!endDateTime.isAfter(startDateTime)) {
            throw new RuntimeException("EndDateTime must be strictly greater than StartDateTime !");
        }

        List<String> platformOrderIds = platformOrderService.fetchInvoicedShippedOrdersForArchiving(
                startDateTime, endDateTime, excludedShops, excludedTrackingNumbersRegex);

        @lombok.Cleanup("shutdown")
        ExecutorService throttlingExecutorService = ThrottlingExecutorService.createExecutorService(DEFAULT_NUMBER_OF_THREADS,
                MABANG_API_RATE_LIMIT_PER_MINUTE, TimeUnit.MINUTES);

        int archived = 0;
        for (List<String> batch : Lists.partition(platformOrderIds, IPlatformOrderMabangService.ORDER_BATCH_SIZE)) {
            List<CompletableFuture<String>> requests = batch.stream()
                    .map(id -> CompletableFuture.supplyAsync(() -> archive(id), throttlingExecutorService))
                    .collect(Collectors.toList());
            // Only the job thread collects results. Workers never mutate the same list.
            List<String> successful = requests.stream().map(CompletableFuture::join)
                    .filter(java.util.Objects::nonNull).collect(Collectors.toList());
            if (!successful.isEmpty()) {
                try {
                    JSONObject result = platformOrderMabangService.syncOrdersFromMabang(successful);
                    JSONArray synced = result.getJSONArray("synced_order_ids");
                    Set<String> missing = new HashSet<>(successful);
                    for (int i = 0; i < synced.length(); i++) {
                        missing.remove(synced.getString(i));
                    }
                    if (!missing.isEmpty()) {
                        throw new JobExecutionException("Archived orders missing from Mabang sync: " + missing);
                    }
                } catch (JSONException | RuntimeException e) {
                    throw new JobExecutionException("Archived orders need reconciliation: " + successful, e);
                }
            }
            archived += successful.size();
        }
        log.info("{}/{} order archiving requests have succeeded.", archived, platformOrderIds.size());
    }

    String archive(String id) {
        try {
            ArchiveOrderRequest request = new ArchiveOrderRequest(new ArchiveOrderRequestBody(id));
            return request.send().success() ? id : null;
        } catch (RuntimeException e) {
            log.error("Mabang archive request failed for order {}", id, e);
            return null;
        }
    }
}
