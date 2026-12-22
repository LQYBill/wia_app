package org.jeecg.modules.business.domain.shippingInvoice;

import com.google.common.collect.Lists;
import lombok.RequiredArgsConstructor;
import org.jeecg.modules.business.entity.*;
import org.jeecg.modules.business.mapper.PlatformOrderContentMapper;
import org.jeecg.modules.business.mapper.SkuDeclaredValueMapper;
import org.jeecg.modules.business.service.ILogisticInsuranceService;
import org.jeecg.modules.business.vo.SkuWeightDiscountServiceFees;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;

@Component
@RequiredArgsConstructor
class ShippingFeeDataLoader {
    private static final int BATCH_SIZE = 500;
    private final PlatformOrderContentMapper contents;
    private final SkuDeclaredValueMapper declarations;
    private final ILogisticInsuranceService insurance;

    // One snapshot per calculation. Never retain client or order data across requests.
    static final class Data {
        final Map<String, BigDecimal> weights = new HashMap<>();
        final Map<String, BigDecimal> serviceFees = new HashMap<>();
        final Map<String, BigDecimal> declared = new HashMap<>();
        final Map<String, Map<String, LogisticInsurance>> insuranceByChannel = new HashMap<>();

        LogisticInsurance insurance(String channelId, String skuId) {
            return insuranceByChannel.getOrDefault(channelId, Collections.emptyMap()).get(skuId);
        }
    }

    Data load(Map<PlatformOrder, List<PlatformOrderContent>> orders,
              Map<String, LogisticChannel> channels, boolean invoiceChannel) {
        Map<String, String> channelIds = new HashMap<>();
        for (LogisticChannel channel : channels.values()) {
            channelIds.putIfAbsent(invoiceChannel ? channel.getInternalName() : channel.getZhName(), channel.getId());
        }
        Data data = new Data();
        loadInsurance(data, orders, order -> channelIds.get(invoiceChannel
                ? order.getInvoiceLogisticChannelName() : order.getLogisticChannelName()));
        Set<String> ids = new LinkedHashSet<>();
        for (List<PlatformOrderContent> rows : orders.values()) {
            if (rows != null) rows.forEach(row -> ids.add(row.getSkuId()));
        }
        ids.remove(null);
        for (List<String> batch : Lists.partition(new ArrayList<>(ids), BATCH_SIZE)) {
            for (SkuWeightDiscountServiceFees sku : contents.getFeesForSkus(batch)) {
                if (sku.getWeight() != null) {
                    data.weights.put(sku.getSkuId(), sku.getDiscount().multiply(BigDecimal.valueOf(sku.getWeight())));
                }
                data.serviceFees.put(sku.getSkuId(), sku.getServiceFees());
            }
            for (SkuDeclaredValue row : declarations.getLatestForSkus(batch)) {
                data.declared.putIfAbsent(row.getSkuId(), row.getDeclaredValue());
            }
        }
        return data;
    }

    void loadInsurance(Data data, Map<PlatformOrder, List<PlatformOrderContent>> orders,
                       Function<PlatformOrder, String> channelFor) {
        Map<String, Set<String>> groups = new HashMap<>();
        orders.forEach((order, rows) -> {
            String id = channelFor.apply(order);
            if (id == null || id.isEmpty() || rows == null) return;
            Set<String> skus = groups.computeIfAbsent(id, key -> new LinkedHashSet<>());
            for (PlatformOrderContent row : rows) {
                if (row.getSkuId() != null) skus.add(row.getSkuId());
            }
        });
        groups.forEach((id, skus) -> {
            Map<String, LogisticInsurance> prices = new HashMap<>();
            for (List<String> batch : Lists.partition(new ArrayList<>(skus), BATCH_SIZE)) {
                for (LogisticInsurance row : insurance.getInsuranceFeesBySkuIds(batch, id)) {
                    prices.put(row.getSkuId(), row);
                }
            }
            data.insuranceByChannel.put(id, prices);
        });
    }
}
