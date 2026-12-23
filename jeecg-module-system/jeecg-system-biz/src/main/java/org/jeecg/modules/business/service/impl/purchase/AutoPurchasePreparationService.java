package org.jeecg.modules.business.service.impl.purchase;

import org.jeecg.modules.business.entity.*;
import org.jeecg.modules.business.mapper.AutoPurchaseMapper;
import org.jeecg.modules.business.service.*;
import org.jeecg.modules.business.vo.SkuOrderPage;
import org.jeecg.modules.business.vo.SkuQuantity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.Collectors;

/** Atomically reserves a client's daily invoice before any email or purchase-plan side effects. */
@Service
public class AutoPurchasePreparationService {
    private final AutoPurchaseMapper runs;
    private final ISkuService skus;
    private final IPurchaseOrderService purchases;

    public AutoPurchasePreparationService(AutoPurchaseMapper runs, ISkuService skus, IPurchaseOrderService purchases) {
        this.runs = runs; this.skus = skus; this.purchases = purchases;
    }

    @Transactional(rollbackFor = Exception.class)
    public AutoPurchaseRun prepare(Client client, String day, String recipient, boolean markPaid, String mabangUsername) throws Exception {
        if (runs.lockClient(client.getId()) == null) throw new IllegalArgumentException("Client is not active: " + client.getInternalCode());
        AutoPurchaseRun existing = runs.findBlockingRun(client.getId(), day);
        if (existing != null) return existing;
        List<Sku> eligible = runs.eligibleSkus(client.getId());
        if (eligible.isEmpty()) return null;
        Map<String, Integer> demand = skus.getInventoryByClientCode(client.getInternalCode()).stream()
                .collect(Collectors.toMap(SkuOrderPage::getId, row -> row.getQtyInOrdersNotShipped() == null ? 0 : row.getQtyInOrdersNotShipped()));
        List<SkuQuantity> items = shortages(eligible, demand);
        if (items.isEmpty()) return null;
        AutoPurchaseRun run = new AutoPurchaseRun();
        run.setId(UUID.randomUUID().toString());
        run.setClientId(client.getId());
        run.setRecipient(recipient);
        run.setMabangUsername(mabangUsername);
        run.setAutoMarkPaid(markPaid);
        run.setPurchaseId(purchases.addAutomaticPurchase(client, items));
        run.setEmailSent(false);
        run.setPlanState("READY");
        if (markPaid) purchases.setPaid(Collections.singletonList(purchases.getById(run.getPurchaseId()).getInvoiceNumber()));
        runs.insert(run, day);
        return run;
    }

    static List<SkuQuantity> shortages(List<Sku> eligible, Map<String, Integer> demand) {
        List<SkuQuantity> items = new ArrayList<>();
        Set<String> seenCodes = new HashSet<>();
        for (Sku sku : eligible) {
            int required = demand.getOrDefault(sku.getId(), 0);
            if (required <= 0) continue;

            String code = sku.getErpCode();
            if (code == null || code.isBlank() || !seenCodes.add(code)) {
                throw new IllegalArgumentException("Missing or duplicate ERP codes in automatic purchase SKUs");
            }
            Integer available = sku.getAvailableAmount();
            Integer inbound = sku.getPurchasingAmount();
            if (available == null || inbound == null) {
                throw new IllegalStateException("Incomplete database stock for " + code);
            }
            long missing = (long) required - available - inbound;
            if (missing > 0) items.add(new SkuQuantity(sku.getId(), code, Math.toIntExact(missing)));
        }
        return items;
    }
}
