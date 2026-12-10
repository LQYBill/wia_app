package org.jeecg.modules.business.domain.job;

import com.google.common.collect.Lists;
import com.google.common.util.concurrent.RateLimiter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.jeecg.modules.business.domain.api.mabang.dochangeorder.*;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.*;
import org.jeecg.modules.business.mapper.LogisticChannelMapper;
import org.jeecg.modules.business.service.EmailService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import javax.mail.MessagingException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Slf4j
@DisallowConcurrentExecution
public class WsOrderAddressJob implements Job {
    @Autowired
    private LogisticChannelMapper channelMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EmailService emailService;
    private final RateLimiter rateLimiter = RateLimiter.create(5);

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        Set<String> modified = new LinkedHashSet<>();
        JobExecutionException failure = null;
        try {
            processOrders(modified);
        } catch (JobExecutionException e) {
            failure = e;
        } catch (RuntimeException e) {
            failure = new JobExecutionException(e);
        }

        if (modified.isEmpty()) {
            if (failure != null) {
                throw failure;
            }
            return;
        }

        Map<String, Object> model = new HashMap<>();
        model.put("orders", modified);
        model.put("failed", failure != null);
        model.put("time", ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")));
        String subject = String.format("威狮订单任务%s，本次修改 %d 单", failure == null ? "完成" : "异常", modified.size());
        try {
            emailService.newSendSimpleMessage("service@wia-sourcing.com", subject, "wsOrderAddress.ftl", model);
        } catch (MessagingException | RuntimeException e) {
            if (failure == null) {
                throw new JobExecutionException("Failed to send WS order summary", e);
            }
            failure.addSuppressed(e);
        }
        if (failure != null) {
            throw failure;
        }
    }

    private void processOrders(Set<String> modified) throws JobExecutionException {
        Set<String> channels = new HashSet<>(channelMapper.listWsChannelNames());
        Map<String, String> pending = new HashMap<>();
        jdbc.query("SELECT platform_order_id, target_hash FROM ws_order_address_retry",
                (RowCallbackHandler) row -> pending.put(row.getString(1), row.getString(2)));
        int completed = 0;
        int failed = 0;
        if (channels.isEmpty()) {
            log.info("No WS logistics channels configured");
            return;
        }
        LocalDateTime end = LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
        List<OrderListRequestBody> requests = new ArrayList<>();
        requests.addAll(recentOrders(OrderStatus.Pending, end));
        requests.addAll(recentOrders(OrderStatus.Preparing, end));
        // An outstanding retry may be older than the discovery window.
        Set<String> outstanding = new HashSet<>(pending.keySet());
        for (List<String> ids : Lists.partition(new ArrayList<>(outstanding), 10)) {
            requests.add(new OrderListRequestBody().setPlatformOrderIds(ids));
        }
        for (OrderListRequestBody request : requests) {
            boolean byId = request.parameters().containsKey("platformOrderIds");
            if (byId && outstanding.isEmpty()) {
                break;
            }
            OrderListRawStream pages = new OrderListRawStream(request);
            OrderListResponse page = pages.attempt();
            while (page != null) {
                for (Order order : page.getData().toJavaList(Order.class)) {
                    boolean unseenRetry = outstanding.remove(order.getPlatformOrderId());
                    // ID lookup returns all statuses. Raw status 2 covers both pending and preparing.
                    if (byId && (!unseenRetry || !OrderStatus.Preparing.getCode().equals(order.getStatus()))) {
                        continue;
                    }
                    try {
                        if (updateOrder(order, channels, pending, modified)) {
                            completed++;
                        }
                    } catch (RuntimeException e) {
                        failed++;
                        log.error("Failed to process WS address for order {}", order.getPlatformOrderId(), e);
                    }
                }
                page = pages.hasNext() ? pages.next() : null;
            }
        }
        log.info("WS address job completed {} orders with {} failures", completed, failed);
        if (failed > 0) {
            throw new JobExecutionException("Failed to process " + failed + " WS orders");
        }
    }

    static List<OrderListRequestBody> recentOrders(OrderStatus status, LocalDateTime end) {
        List<OrderListRequestBody> requests = new ArrayList<>();
        end = end.withNano(0);
        for (LocalDateTime start = end.minusDays(5); !start.isAfter(end); ) {
            LocalDateTime until = start.plusDays(1);
            if (until.isAfter(end)) {
                until = end;
            }
            requests.add(new OrderListRequestBody().setStatus(status).setDatetimeType(DateType.UPDATE)
                    .setStartDate(start).setEndDate(until));
            start = until.plusSeconds(1);
        }
        return requests;
    }

    boolean updateOrder(Order order, Set<String> channels, Map<String, String> pending, Set<String> modified) {
        String id = order.getPlatformOrderId();
        String channel = order.getLogisticChannelName();
        String expected = pending.get(id);
        boolean hasAlternate = StringUtils.isNotBlank(order.getAddress2());
        if (!channels.contains(channel) || (!hasAlternate && expected == null)) {
            if (expected != null) {
                forget(id, pending);
            }
            return false;
        }
        if (StringUtils.isBlank(id)) {
            throw new IllegalStateException("Missing Mabang platform order ID");
        }
        if (hasAlternate) {
            String merged = mergeAddress(order.getAddress(), order.getAddress2());
            String hash = targetHash(channel, merged);
            // Commit the intent before calling Mabang, including when its response is lost.
            jdbc.update("INSERT INTO ws_order_address_retry (platform_order_id, target_hash) VALUES (?, ?) " +
                    "ON DUPLICATE KEY UPDATE target_hash = VALUES(target_hash)", id, hash);
            pending.put(id, hash);
            changeAddress(id, merged);
            modified.add(id);
        } else if (!expected.equals(targetHash(channel, order.getAddress()))) {
            // A different channel or destination was assigned after this attempt.
            forget(id, pending);
            return false;
        }
        clearChannel(id);
        modified.add(id);
        forget(id, pending);
        return true;
    }

    private static String targetHash(String channel, String address) {
        return DigestUtils.sha256Hex(channel + '\u0000' + StringUtils.stripToEmpty(address));
    }

    private void forget(String id, Map<String, String> pending) {
        jdbc.update("DELETE FROM ws_order_address_retry WHERE platform_order_id = ?", id);
        pending.remove(id);
    }

    void changeAddress(String id, String merged) {
        rateLimiter.acquire();
        ChangeOrderRequestBody body = ChangeOrderRequestBody.mergeAlternateAddress(id, merged);
        ChangeOrderResponse response = new ChangeOrderRequest(body).sendOnce();
        if (!response.success()) {
            throw new IllegalStateException("Mabang address change failed: " + response.getMessage());
        }
    }

    void clearChannel(String id) {
        rateLimiter.acquire();
        if (!new ClearLogisticRequest(new ClearLogisticRequestBody(id)).send().success()) {
            throw new IllegalStateException("Mabang logistics clear failed");
        }
    }

    static String mergeAddress(String address, String alternate) {
        String primary = StringUtils.stripToEmpty(address);
        String extra = StringUtils.strip(alternate);
        if (primary.isEmpty()) {
            return extra;
        }
        if (primary.equals(extra) || primary.endsWith(" " + extra)) {
            return address;
        }
        return primary + " " + extra;
    }
}
