package org.jeecg.modules.business.domain.job;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONException;
import org.codehaus.jettison.json.JSONObject;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.*;
import org.jeecg.modules.business.domain.api.mabang.orderDoOrderAbnormal.OrderSuspendRequest;
import org.jeecg.modules.business.domain.api.mabang.orderDoOrderAbnormal.OrderSuspendRequestBody;
import org.jeecg.modules.business.domain.api.mabang.orderDoOrderAbnormal.OrderSuspendResponse;
import org.jeecg.modules.business.entity.PlatformOrder;
import org.jeecg.modules.business.entity.Shop;
import org.jeecg.modules.business.service.IPlatformOrderMabangService;
import org.jeecg.modules.business.service.IPlatformOrderService;
import org.jeecg.modules.business.service.IShopService;
import org.jeecg.modules.business.vo.Responses;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.CronTrigger;
import org.quartz.Job;
import org.quartz.JobDataMap;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.toList;
import static org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderStatus.*;

@Setter
@Component
@Slf4j
@DisallowConcurrentExecution
public class MabangJob implements Job {

    @Autowired
    private IPlatformOrderMabangService platformOrderMabangService;

    @Autowired
    private IPlatformOrderService platformOrderService;

    @Autowired
    private IShopService shopService;

    private static final Integer DEFAULT_NUMBER_OF_DAYS = 5;
    private static final Integer SKIP_RECENT_MINUTES = 5;
    private static final String ABNORMAL_TYPE_LABEL = "订单在平台已发货";
    private static final List<OrderStatus> DEFAULT_STATUSES = Arrays.asList(AllUnshipped, Shipped, Completed, Obsolete);
    private static final Integer DEFAULT_NUMBER_OF_THREADS = 2;
    private static final Integer MABANG_API_RATE_LIMIT_PER_MINUTE = 10;

    private static DateType defaultDateType(OrderStatus status) {
        switch (status) {
            case Pending:
            case Preparing:
            case AllUnshipped:
                return DateType.CREATE;
            case Obsolete:
                return DateType.UPDATE;
            default:
                return DateType.EXPRESS;
        }
    }

    List<Order> fetchOrders(OrderListRequestBody body) {
        return new OrderListStream(new OrderListRawStream(body)).all();
    }

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        LocalDateTime endDateTime = LocalDateTime.now(ZoneId.of(ZoneId.SHORT_IDS.get("CTT"))).minusMinutes(SKIP_RECENT_MINUTES);
        LocalDateTime startDateTime = endDateTime.minusDays(DEFAULT_NUMBER_OF_DAYS);
        DateType dateTypeOverride = null;
        boolean overrideRestriction = false;
        List<OrderStatus> statuses = DEFAULT_STATUSES;
        JobDataMap jobDataMap = context.getMergedJobDataMap();
        String parameter = ((String) jobDataMap.get("parameter"));
        if (parameter != null && !parameter.trim().isEmpty()) {
            try {
                JSONObject jsonObject = new JSONObject(parameter);
                JSONArray statusCodes = jsonObject.isNull("status") ? null : jsonObject.getJSONArray("status");
                if (null != statusCodes) {
                    statuses = new ArrayList<>();
                    for (int i = 0; i < statusCodes.length(); i++) {
                        OrderStatus status = OrderStatus.fromCode(statusCodes.getInt(i));
                        if (status == null) throw new JobExecutionException("Unknown Mabang order status");
                        statuses.add(status);
                    }
                }
                if (!jsonObject.isNull("startDateTime")) {
                    String startDateStr = jsonObject.getString("startDateTime");
                    startDateTime = LocalDateTime.parse(startDateStr);
                }
                if (!jsonObject.isNull("endDateTime")) {
                    String endDateStr = jsonObject.getString("endDateTime");
                    endDateTime = LocalDateTime.parse(endDateStr);
                }
                // Scheduled runs must not inherit the legacy paid-time filter for resends.
                if (!(context.getTrigger() instanceof CronTrigger) && !jsonObject.isNull("dateType")) {
                    dateTypeOverride = DateType.fromCode(jsonObject.getInt("dateType"));
                    if (dateTypeOverride == null) throw new JobExecutionException("Unknown Mabang dateType");
                }
                if (!jsonObject.isNull("override")) {
                    overrideRestriction = jsonObject.getBoolean("override");
                }
            } catch (JSONException e) {
                throw new JobExecutionException("Invalid Mabang order sync parameters", e);
            }
        }

        if (!endDateTime.isAfter(startDateTime)) {
            throw new RuntimeException("EndDateTime must be strictly greater than StartDateTime !");
        } else if (endDateTime.minusDays(30).isAfter(startDateTime) && !overrideRestriction) {
            throw new RuntimeException("No more than 30 days can separate startDateTime and endDateTime !");
        }

        List<String> fulfilledOrderIds = new ArrayList<>();
        try {
            while (startDateTime.isBefore(endDateTime)) {
                LocalDateTime dayBeforeEndDateTime = endDateTime.minusDays(1);
                if (dayBeforeEndDateTime.isBefore(startDateTime)) dayBeforeEndDateTime = startDateTime;
                for (OrderStatus status : statuses) {
                    DateType dateType = dateTypeOverride == null ? defaultDateType(status) : dateTypeOverride;
                    OrderListRequestBody body = OrderListRequestBodys
                            .allOrderOfDateTypeOfStatus(dayBeforeEndDateTime, endDateTime, dateType, status);
                    List<Order> orders = fetchOrders(body);
                    log.info("{} {} orders from {} to {} ({}) to be inserted/updated.", orders.size(), status,
                            dayBeforeEndDateTime, endDateTime, dateType);
                    platformOrderMabangService.saveOrderFromMabang(orders);
                    fulfilledOrderIds.addAll(
                            orders.stream()
                                    .filter(order -> !order.isResend() && (order.isPending() || order.isPreparing()))
                                    .filter(Order::isFulfilled)
                                    .map(Order::getPlatformOrderId)
                                    .collect(Collectors.toList()));
                }
                endDateTime = dayBeforeEndDateTime;
            }
        } catch (OrderListRequestErrorException e) {
            throw new RuntimeException(e);
        }

        try {
            @lombok.Cleanup("shutdown")
            ExecutorService throttlingExecutorService = ThrottlingExecutorService.createExecutorService(
                    DEFAULT_NUMBER_OF_THREADS,
                    MABANG_API_RATE_LIMIT_PER_MINUTE,
                    TimeUnit.MINUTES);
            Responses responses = new Responses();
            List<String> orderIdsToSuspend = filterOrdersAllowedToSetAbnormal(fulfilledOrderIds);
            log.info("{} orders are at least partially fulfilled by third party, suspending those orders now.",
                    orderIdsToSuspend.size());
            List<CompletableFuture<Responses>> futures = orderIdsToSuspend.stream()
                    .map(id -> CompletableFuture.supplyAsync(() -> {
                        OrderSuspendRequestBody body = new OrderSuspendRequestBody(
                                id,
                                ABNORMAL_TYPE_LABEL,
                                "mabangJob"
                        );
                        OrderSuspendRequest request = new OrderSuspendRequest(body);
                        OrderSuspendResponse response = request.send();
                        Responses r = new Responses();
                        if (response.success())
                            r.addSuccess(id);
                        else
                            r.addFailure(id);
                        return r;
                    }, throttlingExecutorService))
                    .collect(toList());
            List<Responses> results = futures.stream().map(CompletableFuture::join).collect(toList());
            results.forEach(r -> {
                responses.getSuccesses().addAll(r.getSuccesses());
                responses.getFailures().addAll(r.getFailures());
            });
            log.info("{}/{} orders suspended successfully by {}.", responses.getSuccesses().size(), orderIdsToSuspend.size(), "mabangJob");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private List<String> filterOrdersAllowedToSetAbnormal(List<String> fulfilledOrderIds) {
        if (fulfilledOrderIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> distinctFulfilledOrderIds = new ArrayList<>(new LinkedHashSet<>(fulfilledOrderIds));
        List<PlatformOrder> localOrders = platformOrderService.lambdaQuery()
                .select(PlatformOrder::getPlatformOrderId, PlatformOrder::getAlreadySetAbnormal, PlatformOrder::getShopId)
                .in(PlatformOrder::getPlatformOrderId, distinctFulfilledOrderIds)
                .list();
        Set<String> alreadySetAbnormalOrderIds = localOrders.stream()
                .filter(order -> "1".equals(order.getAlreadySetAbnormal()))
                .map(PlatformOrder::getPlatformOrderId)
                .collect(Collectors.toSet());
        Set<String> skipPlatformFulfilledAbnormalShopIds = getSkipPlatformFulfilledAbnormalShopIds(localOrders);
        Set<String> shopSkippedOrderIds = localOrders.stream()
                .filter(order -> skipPlatformFulfilledAbnormalShopIds.contains(order.getShopId()))
                .map(PlatformOrder::getPlatformOrderId)
                .collect(Collectors.toSet());

        if (!alreadySetAbnormalOrderIds.isEmpty()) {
            log.info("{} fulfilled orders already set abnormal, skipping suspension: {}",
                    alreadySetAbnormalOrderIds.size(), alreadySetAbnormalOrderIds);
        }
        if (!shopSkippedOrderIds.isEmpty()) {
            log.info("{} fulfilled orders belong to shops configured to skip platform fulfilled abnormal, skipping suspension: {}",
                    shopSkippedOrderIds.size(), shopSkippedOrderIds);
        }

        return distinctFulfilledOrderIds.stream()
                .filter(id -> !shopSkippedOrderIds.contains(id))
                .filter(id -> !alreadySetAbnormalOrderIds.contains(id))
                .collect(toList());
    }

    private Set<String> getSkipPlatformFulfilledAbnormalShopIds(List<PlatformOrder> localOrders) {
        List<String> shopIds = localOrders.stream()
                .map(PlatformOrder::getShopId)
                .filter(id -> id != null && !id.trim().isEmpty())
                .distinct()
                .collect(toList());
        if (shopIds.isEmpty()) {
            return Collections.emptySet();
        }

        return shopService.lambdaQuery()
                .select(Shop::getId, Shop::getSkipPlatformFulfilledAbnormal)
                .in(Shop::getId, shopIds)
                .eq(Shop::getSkipPlatformFulfilledAbnormal, "1")
                .list()
                .stream()
                .map(Shop::getId)
                .collect(Collectors.toSet());
    }

}
