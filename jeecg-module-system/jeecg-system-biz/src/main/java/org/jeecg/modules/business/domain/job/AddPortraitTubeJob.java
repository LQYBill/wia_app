package org.jeecg.modules.business.domain.job;

import com.alibaba.fastjson.JSON;
import com.google.common.collect.Lists;
import com.google.common.util.concurrent.RateLimiter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONException;
import org.codehaus.jettison.json.JSONObject;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ChangeOrderRequest;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ChangeOrderRequestBody;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.ChangeOrderResponse;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.*;
import org.jeecg.modules.business.entity.PlatformOrder;
import org.jeecg.modules.business.service.IPlatformOrderService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Slf4j
@DisallowConcurrentExecution
public class AddPortraitTubeJob implements Job {

    private static final Integer DEFAULT_NUMBER_OF_DAYS = 5;
    private static final int MAXIMUM_CANVAS_IN_TUBE = 3;
    private static final int MAXIMUM_56_CANVAS_IN_TUBE = 3;

    private static final List<String> DEFAULT_SHOPS = Arrays.asList("JCH3", "JCH4", "JCH5");
    private static final Integer DEFAULT_NUMBER_OF_THREADS = 10;
    private static final int MAX_REQUEST_ATTEMPTS = 3;
    private static final long RATE_LIMIT_DELAY_MS = 60_000;
    private static final String TUBE_40_SKU = "PJ95430040-WIA";
    private static final String TUBE_50_SKU = "PJ95530040-WIA";
    private static final String RETIRED_TUBE_60_SKU_SINGLE_DOUBLE = "PJ349600045-JCH";
    private static final String TUBE_60_SKU_TREBLE = "PJ349600048-JCH";

    // Include retired tubes so existing order items can be removed when applying the new rules.
    private static final List<String> TUBE_SKUS = Arrays.asList(
            "PJ95310032-WIA", "PJ349600032-JCH", "PJ95330045-WIA", "PJ95530032-WIA", "PJ95430032-WIA",
            "PJ349500032-JCH", "PJ349400032-JCH", "PJ95330032-WIA", "PJ349500045-JCH", "PJ349400045-JCH",
            TUBE_40_SKU, TUBE_50_SKU, RETIRED_TUBE_60_SKU_SINGLE_DOUBLE, TUBE_60_SKU_TREBLE);
    private static final String PREFIX_50_CANVAS = "JJ2501";
    private static final String PREFIX_50_CANVAS_CHROME = "JJ2001";
    private static final String PREFIX_40_CANVAS = "JJ2500";
    private static final String PREFIX_40_CANVAS_CHROME = "JJ2000";
    private static final String PREFIX_30_CANVAS = "JJ2502";
    private static final String PREFIX_30_CANVAS_CHROME = "JJ2002";
    // 亚麻棉
    private static final String REGEX_NEW_56_CANVAS = "JJ314.*02.*-JCH";
    private static final String REGEX_NEW_46_CANVAS = "JJ314.*01.*-JCH";
    private static final String REGEX_NEW_36_CANVAS = "JJ314.*00.*-JCH";
    // UV
    private static final String REGEX_UV_30_CANVAS = "JJ989.*00.*-JCH";
    private static final String REGEX_UV_40_CANVAS = "JJ989.*01.*-JCH";
    private static final String REGEX_UV_50_CANVAS = "JJ989.*02.*-JCH";

    /**
     * SKU-to-canvas rule mapping. The order matters: prefix rules should be evaluated before regex rules.
     */
    enum CanvasSkuRule {
        // Each triptych set requires its own tube.
        PREFIX_TRIPTYCH_00("JJ25VF00", null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.triptych40TubeCount += quantity;
            }
        },
        PREFIX_TRIPTYCH_01("JJ25VF01", null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.triptych50TubeCount += quantity;
            }
        },
        PREFIX_TRIPTYCH_02("JJ25VF02", null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.triptych60TubeCount += quantity;
            }
        },
        // Prefix rules for standard canvas SKUs
        PREFIX_50(PREFIX_50_CANVAS, null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas50Count += quantity;
            }
        },
        PREFIX_50_CHROME(PREFIX_50_CANVAS_CHROME, null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas50Count += quantity;
            }
        },
        PREFIX_40(PREFIX_40_CANVAS, null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas40Count += quantity;
            }
        },
        PREFIX_40_CHROME(PREFIX_40_CANVAS_CHROME, null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas40Count += quantity;
            }
        },
        PREFIX_30(PREFIX_30_CANVAS, null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas30Count += quantity;
            }
        },
        PREFIX_30_CHROME(PREFIX_30_CANVAS_CHROME, null) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas30Count += quantity;
            }
        },
        // New ordinary canvas SKUs: JJ25 + two letters + size code + optional suffix.
        // Triptych prefix rules above must take precedence over these general rules.
        REGEX_LETTER_30(null, "JJ25[A-Za-z]{2}00.*") {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas30Count += quantity;
            }
        },
        REGEX_LETTER_40(null, "JJ25[A-Za-z]{2}01.*") {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas40Count += quantity;
            }
        },
        REGEX_LETTER_50(null, "JJ25[A-Za-z]{2}02.*") {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvas50Count += quantity;
            }
        },
        // Regex rules for special canvases
        REGEX_NEW_36(null, REGEX_NEW_36_CANVAS) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvasNew36Count += quantity;
            }
        },
        REGEX_NEW_46(null, REGEX_NEW_46_CANVAS) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvasNew46Count += quantity;
            }
        },
        REGEX_NEW_56(null, REGEX_NEW_56_CANVAS) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvasNew56Count += quantity;
            }
        },
        REGEX_UV_30(null, REGEX_UV_30_CANVAS) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvasUV30Count += quantity;
            }
        },
        REGEX_UV_40(null, REGEX_UV_40_CANVAS) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvasUV40Count += quantity;
            }
        },
        REGEX_UV_50(null, REGEX_UV_50_CANVAS) {
            @Override
            void apply(CanvasCounts counts, int quantity) {
                counts.canvasUV50Count += quantity;
            }
        };

        private final String prefix;
        private final String regex;

        CanvasSkuRule(String prefix, String regex) {
            this.prefix = prefix;
            this.regex = regex;
        }

        boolean matches(String sku) {
            if (prefix != null) {
                return sku.startsWith(prefix);
            }
            return sku.matches(regex);
        }

        abstract void apply(CanvasCounts counts, int quantity);
    }

    static boolean applyCanvasRules(String sku, int quantity, CanvasCounts counts) {
        for (CanvasSkuRule rule : CanvasSkuRule.values()) {
            if (rule.matches(sku)) {
                rule.apply(counts, quantity);
                return true;
            }
        }
        return false;
    }

    @Autowired
    private IPlatformOrderService platformOrderService;

    // Leave room under Mabang's 300/minute limit for other jobs sharing the API credentials.
    private final RateLimiter requestRate = RateLimiter.create(4);
    private final AtomicLong rateLimitedUntil = new AtomicLong(System.nanoTime());

    private static class JobParams {
        private final LocalDateTime startDateTime;
        private final LocalDateTime endDateTime;
        private final List<String> shops;

        private JobParams(LocalDateTime startDateTime, LocalDateTime endDateTime, List<String> shops) {
            this.startDateTime = startDateTime;
            this.endDateTime = endDateTime;
            this.shops = shops;
        }
    }

    private JobParams resolveJobParams(JobExecutionContext context) {
        LocalDateTime endDateTime = LocalDateTime.now();
        LocalDateTime startDateTime = endDateTime.minusDays(DEFAULT_NUMBER_OF_DAYS);
        List<String> shops = DEFAULT_SHOPS;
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
                if (!jsonObject.isNull("shops")) {
                    JSONArray shopsArray = jsonObject.getJSONArray("shops");
                    List<String> shopList = new ArrayList<>();
                    for (int i = 0; i < shopsArray.length(); i++) {
                        shopList.add(shopsArray.getString(i));
                    }
                    shops = shopList;
                }
            } catch (JSONException e) {
                log.error("Error while parsing parameter as JSON, falling back to default parameters.");
            }
        }
        return new JobParams(startDateTime, endDateTime, shops);
    }

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        JobParams params = resolveJobParams(context);
        LocalDateTime startDateTime = params.startDateTime;
        LocalDateTime endDateTime = params.endDateTime;
        List<String> shops = params.shops;
        if (!endDateTime.isAfter(startDateTime)) {
            throw new RuntimeException("EndDateTime must be strictly greater than StartDateTime !");
        }

        List<PlatformOrder> platformOrders = platformOrderService.fetchUninvoicedOrdersForShops(startDateTime, endDateTime, shops);
        List<String> platformOrderIds = platformOrders.stream().map(PlatformOrder::getPlatformOrderId)
                .distinct().collect(Collectors.toList());
        List<List<String>> platformOrderIdLists = Lists.partition(platformOrderIds, 10);

        ExecutorService executor = Executors.newFixedThreadPool(DEFAULT_NUMBER_OF_THREADS);
        try {
            List<CompletableFuture<List<Order>>> lookups = platformOrderIdLists.stream()
                    .map(ids -> CompletableFuture.supplyAsync(() -> {
                        try {
                            return fetchOrders(ids);
                        } catch (RuntimeException failure) {
                            log.error("Mabang portrait tube order lookup failed for orders {}: {}", ids, failureReason(failure));
                            return List.<Order>of();
                        }
                    }, executor))
                    .collect(Collectors.toList());
            List<List<Order>> batches = lookups.stream().map(CompletableFuture::join).collect(Collectors.toList());
            long successfulLookups = batches.stream().filter(batch -> !batch.isEmpty()).count();
            List<Order> mabangOrders = batches.stream().flatMap(List::stream).collect(Collectors.toList());
            log.info("{}/{} requests have succeeded.", successfulLookups, lookups.size());
            log.info("{}/{} mabang orders have been retrieved.", mabangOrders.size(), platformOrderIds.size());

            List<ChangeOrderRequestBody> changes = new ArrayList<>();
            for (Order order : mabangOrders) {
                try {
                    ChangeOrderRequestBody change = buildTubeChange(order);
                    if (change != null) {
                        changes.add(change);
                    }
                } catch (RuntimeException failure) {
                    log.error("Could not calculate portrait tubes for Mabang order {}", order.getPlatformOrderId(), failure);
                }
            }
            log.info("{} order modification requests to be sent to MabangAPI", changes.size());
            List<CompletableFuture<Boolean>> updates = changes.stream()
                    .map(change -> CompletableFuture.supplyAsync(() -> updateTubes(change), executor))
                    .collect(Collectors.toList());
            long successfulUpdates = updates.stream().map(CompletableFuture::join).filter(Boolean::booleanValue).count();
            log.info("{}/{} order modification requests have succeeded.", successfulUpdates, changes.size());
        } finally {
            executor.shutdownNow();
        }
    }

    List<Order> fetchOrders(List<String> orderIds) {
        OrderListRequestBody body = new OrderListRequestBody().setPlatformOrderIds(orderIds);
        return new OrderListStream(new OrderListRawStream(body, page -> {
            for (int attempt = 1; ; attempt++) {
                try {
                    awaitRequestSlot();
                    return sendOrderPage(page);
                } catch (RuntimeException failure) {
                    if (!retryAfter("lookup for orders " + orderIds, attempt, failure)) {
                        throw failure;
                    }
                }
            }
        })).all();
    }

    OrderListResponse sendOrderPage(OrderListRequestBody page) {
        return new OrderListRequest(page).sendOnce();
    }

    ChangeOrderRequestBody buildTubeChange(Order order) {
        Pair<HashSet<Pair<String, Integer>>, HashSet<Pair<String, Integer>>> tubes =
                findCurrentAndAdequateTubes(order.getOrderItems());
        if (tubes.getLeft().equals(tubes.getRight())) {
            return null;
        }
        return ChangeOrderRequestBody.buildChangeOrderRequestBody(order.getPlatformOrderId(), null,
                tubes.getLeft(), tubes.getRight(), null);
    }

    boolean updateTubes(ChangeOrderRequestBody change) {
        String orderId = change.getPlatformOrderId();
        int attempt = 0;
        try {
            for (attempt = 1; ; attempt++) {
                try {
                    awaitRequestSlot();
                    ChangeOrderResponse response = sendTubeChange(change);
                    if (response.success()) {
                        return true;
                    }
                    throw new ChangeRejected(response);
                } catch (RuntimeException failure) {
                    if (!retryAfter("portrait tube update for order " + orderId, attempt, failure)) {
                        throw failure;
                    }
                    if (!isRateLimited(failure)) {
                        // The write may have reached Mabang. Recalculate from live items before sending it again.
                        Order latestOrder = fetchOrders(List.of(orderId)).stream()
                                .filter(order -> orderId.equals(order.getPlatformOrderId()))
                                .findFirst()
                                .orElseThrow(() -> new IllegalStateException("Order could not be reloaded"));
                        if (!OrderStatus.Preparing.getCode().equals(latestOrder.getStatus())) {
                            throw new IllegalStateException("Order is no longer pending or preparing");
                        }
                        change = buildTubeChange(latestOrder);
                        if (change == null) {
                            log.info("Mabang portrait tubes already correct after rechecking order {}", orderId);
                            return true;
                        }
                    }
                }
            }
        } catch (RuntimeException failure) {
            log.error("Mabang portrait tube update failed for order {} (attempt {}): {}",
                    orderId, attempt, failureReason(failure));
            return false;
        }
    }

    ChangeOrderResponse sendTubeChange(ChangeOrderRequestBody change) {
        return new ChangeOrderRequest(change).sendOnce();
    }

    void awaitRequestSlot() {
        do {
            long remainingNanos = rateLimitedUntil.get() - System.nanoTime();
            if (remainingNanos > 0) {
                pause(Math.max(1, TimeUnit.NANOSECONDS.toMillis(remainingNanos)));
                continue;
            }
            requestRate.acquire();
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("Mabang request interrupted");
            }
            if (rateLimitedUntil.get() - System.nanoTime() <= 0) {
                return;
            }
        } while (true);
    }

    private boolean retryAfter(String operation, int attempt, RuntimeException failure) {
        boolean rateLimited = isRateLimited(failure);
        if (rateLimited) {
            long nextRequest = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(rateLimitDelay(failure));
            rateLimitedUntil.accumulateAndGet(nextRequest, Math::max);
        }
        if (attempt >= MAX_REQUEST_ATTEMPTS || (!rateLimited && !isTransient(failure))) {
            return false;
        }
        log.warn("Mabang {} failed (attempt {}/{}), retrying: {}",
                operation, attempt, MAX_REQUEST_ATTEMPTS, failureReason(failure));
        if (!rateLimited) {
            pause(1_000L << (attempt - 1));
        }
        return true;
    }

    private static boolean isRateLimited(RuntimeException failure) {
        if ("429".equals(responseCode(failure))) {
            return true;
        }
        String reason = failureReason(failure).toLowerCase(Locale.ROOT);
        return reason.contains("too many attempts") || reason.contains("too many requests")
                || reason.contains("请求过于频繁") || reason.contains("请求频率") || reason.contains("限流");
    }

    private static boolean isTransient(RuntimeException failure) {
        String code = responseCode(failure);
        return failure instanceof ResourceAccessException || (code != null && code.matches("408|50[0234]"));
    }

    private static long rateLimitDelay(RuntimeException failure) {
        if (failure instanceof RestClientResponseException) {
            HttpHeaders headers = ((RestClientResponseException) failure).getResponseHeaders();
            if (headers != null && headers.containsKey(HttpHeaders.RETRY_AFTER)) {
                try {
                    long delay = TimeUnit.SECONDS.toMillis(Long.parseLong(headers.getFirst(HttpHeaders.RETRY_AFTER)));
                    return Math.max(RATE_LIMIT_DELAY_MS, delay);
                } catch (NumberFormatException ignored) {
                    try {
                        long delay = headers.getFirstDate(HttpHeaders.RETRY_AFTER) - System.currentTimeMillis();
                        return Math.max(RATE_LIMIT_DELAY_MS, delay);
                    } catch (IllegalArgumentException invalidDate) {
                        // An invalid Retry-After falls back to one minute.
                    }
                }
            }
        }
        return RATE_LIMIT_DELAY_MS;
    }

    private static String responseCode(RuntimeException failure) {
        if (failure instanceof ChangeRejected) {
            return ((ChangeRejected) failure).responseCode;
        }
        if (failure instanceof OrderListRequestErrorException) {
            return ((OrderListRequestErrorException) failure).getResponseCode();
        }
        if (failure instanceof RestClientResponseException) {
            return String.valueOf(((RestClientResponseException) failure).getRawStatusCode());
        }
        return null;
    }

    private static String failureReason(RuntimeException failure) {
        String code = responseCode(failure);
        String message = failure.getMessage();
        String status = code == null ? failure.getClass().getSimpleName() : "code " + code;
        if (failure instanceof RestClientResponseException) {
            RestClientResponseException http = (RestClientResponseException) failure;
            status = "HTTP " + code;
            message = http.getStatusText();
            try {
                com.alibaba.fastjson.JSONObject body = JSON.parseObject(http.getResponseBodyAsString());
                if (body != null && body.getString("message") != null) {
                    message = body.getString("message");
                }
            } catch (com.alibaba.fastjson.JSONException ignored) {
                // HTTP failures can also come from a proxy serving HTML.
            }
        }
        return message == null || message.isBlank() ? status : status + ": " + message.replaceAll("[\\r\\n]+", " ");
    }

    void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Mabang retry interrupted", interrupted);
        }
    }

    private static class ChangeRejected extends RuntimeException {
        private final String responseCode;

        private ChangeRejected(ChangeOrderResponse response) {
            super(response.getMessage());
            this.responseCode = response.getResponseCode();
        }
    }

    /**
     * Return a pair of sets of tube(String, Integer)s, on the left current tubes (if any, empty if none), on the right the adequate tubes
     *
     * @param orderItems List of order items
     * @return Set of pairs
     */
    private Pair<HashSet<Pair<String, Integer>>, HashSet<Pair<String, Integer>>> findCurrentAndAdequateTubes(List<OrderItem> orderItems) {
        HashSet<Pair<String, Integer>> currentTubes = new HashSet<>();
        HashSet<Pair<String, Integer>> adequateTubes = new HashSet<>();
        CanvasCounts counts = collectCanvasCounts(orderItems, currentTubes);
        addAdequateTubes(adequateTubes, counts);
        return Pair.of(currentTubes, adequateTubes);
    }

    private static CanvasCounts collectCanvasCounts(List<OrderItem> orderItems,
                                                    HashSet<Pair<String, Integer>> currentTubes) {
        CanvasCounts counts = new CanvasCounts();
        for (OrderItem orderItem : orderItems) {
            if (orderItem.isObsolete()) continue;
            String sku = orderItem.getErpCode();
            int quantity = orderItem.getQuantity();
            if (TUBE_SKUS.contains(sku)) {
                currentTubes.add(Pair.of(sku, quantity));
            } else {
                applyCanvasRules(sku, quantity, counts);
            }
        }
        return counts;
    }

    private static void addAdequateTubes(HashSet<Pair<String, Integer>> adequateTubes, CanvasCounts counts) {
        // Aggregate 36*46, 30*40 and 40*60 canvases, with at most three per tube.
        int canvas40TubeCount = counts.canvasNew36Count + counts.canvas30Count + counts.canvas40Count
                + counts.canvasUV30Count + counts.canvasUV40Count;
        addIfPositive(adequateTubes, TUBE_40_SKU,
                (canvas40TubeCount + MAXIMUM_CANVAS_IN_TUBE - 1) / MAXIMUM_CANVAS_IN_TUBE
                        + counts.triptych40TubeCount);
        // Aggregate 46*66 and 50*70 canvases, with at most three per tube.
        int canvas50TubeCount = counts.canvasNew46Count + counts.canvas50Count + counts.canvasUV50Count;
        addIfPositive(adequateTubes, TUBE_50_SKU,
                (canvas50TubeCount + MAXIMUM_CANVAS_IN_TUBE - 1) / MAXIMUM_CANVAS_IN_TUBE
                        + counts.triptych50TubeCount);
        // Pack up to three 56*76 canvases per tube and reserve one tube per triptych set.
        addIfPositive(adequateTubes, TUBE_60_SKU_TREBLE,
                (counts.canvasNew56Count + MAXIMUM_56_CANVAS_IN_TUBE - 1) / MAXIMUM_56_CANVAS_IN_TUBE
                        + counts.triptych60TubeCount);
    }

    static class CanvasCounts {
        private int triptych40TubeCount;
        private int triptych50TubeCount;
        private int triptych60TubeCount;
        private int canvas30Count;
        private int canvas40Count;
        private int canvas50Count;
        private int canvasNew36Count;
        private int canvasNew46Count;
        private int canvasNew56Count;
        private int canvasUV30Count;
        private int canvasUV40Count;
        private int canvasUV50Count;

        int getCanvas50Count() {
            return canvas50Count;
        }

        int getCanvasNew36Count() {
            return canvasNew36Count;
        }

        int getCanvasUV50Count() {
            return canvasUV50Count;
        }
    }

    private static void addIfPositive(HashSet<Pair<String, Integer>> adequateTubes, String sku, int quantity) {
        if (quantity > 0) {
            adequateTubes.add(Pair.of(sku, quantity));
        }
    }
}
