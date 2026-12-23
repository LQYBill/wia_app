package org.jeecg.modules.business.service.impl.purchase;

import org.jeecg.modules.business.entity.*;
import org.jeecg.modules.business.mapper.AutoPurchaseMapper;
import org.jeecg.modules.business.service.*;
import org.jeecg.modules.business.vo.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AutoPurchasePreparationServiceTest {
    private final AutoPurchaseMapper runs = mock(AutoPurchaseMapper.class);
    private final ISkuService skus = mock(ISkuService.class);
    private final IPurchaseOrderService purchases = mock(IPurchaseOrderService.class);
    private final Sku sku = sku();
    private final Client client = client();

    private static Sku sku() {
        Sku result = new Sku();
        result.setId("sku");
        result.setErpCode("ERP");
        result.setAvailableAmount(3);
        result.setPurchasingAmount(2);
        return result;
    }
    private static Client client() {
        Client result = new Client(); result.setId("client"); result.setInternalCode("A"); return result;
    }
    private AutoPurchasePreparationService service() {
        return new AutoPurchasePreparationService(runs, skus, purchases);
    }
    private void setup() throws Exception {
        when(runs.lockClient("client")).thenReturn("client");
        when(runs.eligibleSkus("client")).thenReturn(Collections.singletonList(sku));
        SkuOrderPage row = new SkuOrderPage(); row.setId("sku"); row.setQtyInOrdersNotShipped(12);
        when(skus.getInventoryByClientCode("A")).thenReturn(Collections.singletonList(row));
        when(purchases.addAutomaticPurchase(eq(client), anyList())).thenReturn("purchase");
        PurchaseOrder order = new PurchaseOrder(); order.setInvoiceNumber("PI1");
        when(purchases.getById("purchase")).thenReturn(order);
    }
    @Test void fillsExactShortageUsingDatabaseStockAndInboundQuantities() {
        List<SkuQuantity> result = AutoPurchasePreparationService.shortages(Collections.singletonList(sku),
                Collections.singletonMap("sku", 12));
        assertEquals(7, result.get(0).getQuantity());
        assertTrue(AutoPurchasePreparationService.shortages(Collections.singletonList(sku),
                Collections.singletonMap("sku", 5)).isEmpty());
    }
    @Test void refusesIncompleteStockInsteadOfTreatingItAsZero() {
        sku.setPurchasingAmount(null);
        assertThrows(IllegalStateException.class, () -> AutoPurchasePreparationService.shortages(
                Collections.singletonList(sku), Collections.singletonMap("sku", 12)));
    }
    @Test void ignoresIncompleteStockForSkusWithoutUnshippedDemand() throws Exception {
        setup();
        Sku noDemand = new Sku();
        noDemand.setId("no-demand");
        noDemand.setErpCode("NO-STOCK");
        when(runs.eligibleSkus("client")).thenReturn(Arrays.asList(sku, noDemand));
        SkuOrderPage required = new SkuOrderPage();
        required.setId("sku");
        required.setQtyInOrdersNotShipped(12);
        SkuOrderPage noDemandRow = new SkuOrderPage();
        noDemandRow.setId("no-demand");
        noDemandRow.setQtyInOrdersNotShipped(0);
        when(skus.getInventoryByClientCode("A")).thenReturn(Arrays.asList(required, noDemandRow));
        assertNotNull(service().prepare(client, "2026-11-17", "a@example.com", false, "buyer"));

        verify(purchases).addAutomaticPurchase(eq(client), argThat(items ->
                items.size() == 1 && items.get(0).getQuantity() == 7));
    }
    @Test void skipsPurchaseWhenThereIsNoUnshippedDemand() throws Exception {
        when(runs.lockClient("client")).thenReturn("client");
        when(runs.eligibleSkus("client")).thenReturn(Collections.singletonList(sku));
        when(skus.getInventoryByClientCode("A")).thenReturn(Collections.emptyList());
        assertNull(service().prepare(client, "2026-11-17", "a@example.com", false, "buyer"));

        verifyNoInteractions(purchases);
    }
    @Test void storesInvoiceAndMarksPaidOnlyWhenEnabled() throws Exception {
        setup();
        AutoPurchaseRun result = service().prepare(client, "2026-11-17", "a@example.com", true, "buyer");
        verify(purchases).setPaid(Collections.singletonList("PI1"));
        verify(runs).insert(result, "2026-11-17");
        assertEquals("a@example.com", result.getRecipient());
        assertEquals("purchase", result.getPurchaseId());
    }
    @Test void leavesInvoiceUnpaidWhenDisabled() throws Exception {
        setup(); service().prepare(client, "2026-11-17", "a@example.com", false, "buyer");
        verify(purchases, never()).setPaid(anyList());
    }
    @Test void reusesPendingOrTodaysRunWithoutCreatingAnotherInvoice() throws Exception {
        setup(); AutoPurchaseRun existing = new AutoPurchaseRun();
        when(runs.findBlockingRun("client", "2026-11-17")).thenReturn(existing);
        assertSame(existing, service().prepare(client, "2026-11-17", "changed@example.com", true, "buyer"));
        verifyNoInteractions(purchases, skus);
    }
    @Test void excludesInactiveClientsBeforeAnyPurchaseWork() {
        assertThrows(IllegalArgumentException.class, () -> service().prepare(client, "2026-11-17", "a@example.com", false, "buyer"));
        verifyNoInteractions(purchases, skus);
    }
}
