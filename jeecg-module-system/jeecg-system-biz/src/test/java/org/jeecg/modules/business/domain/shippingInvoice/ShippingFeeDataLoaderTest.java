package org.jeecg.modules.business.domain.shippingInvoice;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.jeecg.modules.business.entity.*;
import org.jeecg.modules.business.mapper.PlatformOrderContentMapper;
import org.jeecg.modules.business.mapper.SkuDeclaredValueMapper;
import org.jeecg.modules.business.service.EstimationGuard;
import org.jeecg.modules.business.service.ILogisticInsuranceService;
import org.jeecg.modules.business.vo.SkuWeightDiscountServiceFees;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.IntStream;

import static java.util.Collections.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShippingFeeDataLoaderTest {
    private final PlatformOrderContentMapper contents = mock(PlatformOrderContentMapper.class);
    private final SkuDeclaredValueMapper declarations = mock(SkuDeclaredValueMapper.class);
    private final ILogisticInsuranceService insurance = mock(ILogisticInsuranceService.class);
    private final ShippingFeeDataLoader loader = new ShippingFeeDataLoader(contents, declarations, insurance);

    private PlatformOrderContent row(String id) {
        PlatformOrderContent row = new PlatformOrderContent();
        row.setSkuId(id);
        row.setQuantity(3);
        return row;
    }

    private PlatformOrder order(String id, String channel) {
        PlatformOrder order = new PlatformOrder();
        order.setId(id);
        order.setShopId(id);
        order.setLogisticChannelName(channel);
        return order;
    }

    private LogisticChannel channel(String id) {
        LogisticChannel channel = new LogisticChannel();
        channel.setId(id);
        channel.setZhName(id);
        return channel;
    }

    @Test
    void sharesSkuDataAcrossShopsButSeparatesInsuranceByChannel() {
        List<String> ids = singletonList("sku");
        when(contents.getFeesForSkus(ids)).thenReturn(singletonList(
                new SkuWeightDiscountServiceFees("sku", "ERP", 250, new BigDecimal("0.8"), BigDecimal.TEN)));
        SkuDeclaredValue declaration = new SkuDeclaredValue();
        declaration.setSkuId("sku");
        declaration.setDeclaredValue(new BigDecimal("1.25"));
        when(declarations.getLatestForSkus(ids)).thenReturn(singletonList(declaration));
        LogisticInsurance price = new LogisticInsurance().setSkuId("sku").setLogisticChannelId("A").setPrice(BigDecimal.ONE);
        when(insurance.getInsuranceFeesBySkuIds(ids, "A")).thenReturn(singletonList(price));
        Map<PlatformOrder, List<PlatformOrderContent>> orders = new LinkedHashMap<>();
        orders.put(order("1", "A"), singletonList(row("sku")));
        orders.put(order("2", "A"), singletonList(row("sku")));
        orders.put(order("3", "B"), singletonList(row("sku")));
        Map<String, LogisticChannel> channels = new HashMap<>();
        channels.put("A", channel("A"));
        channels.put("B", channel("B"));
        ShippingFeeDataLoader.Data data = loader.load(orders, channels, false);
        assertEquals(new BigDecimal("200.0"), data.weights.get("sku"));
        assertEquals(BigDecimal.TEN, data.serviceFees.get("sku"));
        assertSame(price, data.insurance("A", "sku"));
        assertNull(data.insurance("B", "sku"));
        BigDecimal total = ReflectionTestUtils.invokeMethod(new ShippingInvoiceFactory(), "calculateTotalDeclaredValue",
                singletonList(row("sku")), new HashMap<>(), data.declared);
        assertEquals(new BigDecimal("3.75"), total);
        verify(contents).getFeesForSkus(ids);
        verify(declarations).getLatestForSkus(ids);
        verify(insurance).getInsuranceFeesBySkuIds(ids, "A");
        verify(insurance).getInsuranceFeesBySkuIds(ids, "B");
        verifyNoMoreInteractions(contents, declarations, insurance);
    }

    @Test
    void quantityAndChannelPriceAreAppliedToEachLine() {
        PlatformOrderContent row = row("sku");
        LogisticInsurance price = new LogisticInsurance().setPrice(new BigDecimal("0.52"));
        ShippingInvoiceFactory factory = new ShippingInvoiceFactory();
        for (LogisticInsurance insurancePrice : Arrays.asList(price, null)) {
            BigDecimal remaining = ReflectionTestUtils.invokeMethod(factory, "calculateAndUpdateContentFees",
                    singletonMap("sku", BigDecimal.TEN), singletonMap("sku", new BigDecimal("0.35")),
                    order("shop", "A"), new BigDecimal("30"), new BigDecimal("4.25"),
                    BigDecimal.ZERO, emptyMap(), BigDecimal.ZERO, BigDecimal.ZERO, false,
                    new BigDecimal("0.20"), row, new BigDecimal("4.25"), insurancePrice);
            assertEquals(0, remaining.signum());
            assertEquals(new BigDecimal("4.25"), row.getShippingFee());
            assertEquals(new BigDecimal("1.05"), row.getServiceFee());
            assertEquals(new BigDecimal("0.60"), row.getPickingFee());
            assertEquals(insurancePrice == null ? BigDecimal.ZERO : new BigDecimal("1.56"), row.getInsuranceFee());
        }
    }

    @Test
    void noEmptyQueriesAndAtMost500DistinctSkusPerBatch() {
        loader.load(emptyMap(), emptyMap(), false);
        verifyNoInteractions(contents, declarations, insurance);
        List<PlatformOrderContent> rows = new ArrayList<>();
        IntStream.range(0, 501).forEach(i -> rows.add(row("sku" + i)));
        rows.add(row("sku0"));
        loader.load(singletonMap(order("1", "A"), rows), singletonMap("A", channel("A")), false);
        verify(contents).getFeesForSkus(argThat(ids -> ids.size() == 500));
        verify(contents).getFeesForSkus(singletonList("sku500"));
        verify(declarations, times(2)).getLatestForSkus(anyList());
        verify(insurance, times(2)).getInsuranceFeesBySkuIds(anyList(), eq("A"));
        verifyNoMoreInteractions(contents, declarations, insurance);
    }

    @Test
    void concurrentRequestsAreLimitedPerUserAndCanRetry() {
        EstimationGuard guard = new EstimationGuard();
        assertEquals(1L, IntStream.range(0, 32).parallel().filter(i -> guard.tryStart("one")).count());
        assertTrue(guard.tryStart("two"));
        guard.finish("one");
        assertTrue(guard.tryStart("one"));
    }

    @Test
    void bothMappersBindOnlyRequestedIds() throws Exception {
        checkSql("PlatformOrderContentMapper", "getFeesForSkus", "WHERE id IN");
        checkSql("SkuDeclaredValueMapper", "getLatestForSkus", "WHERE sku_id IN");
    }

    private void checkSql(String mapper, String method, String predicate) throws Exception {
        Configuration config = new Configuration();
        String path = "/org/jeecg/modules/business/mapper/xml/" + mapper + ".xml";
        try (InputStream input = getClass().getResourceAsStream(path)) {
            new XMLMapperBuilder(input, config, path, config.getSqlFragments()).parse();
        }
        String id = "org.jeecg.modules.business.mapper." + mapper + "." + method;
        String sql = config.getMappedStatement(id).getBoundSql(singletonMap("ids", Arrays.asList("x", "y")))
                .getSql().replaceAll("\\s+", "");
        assertTrue(sql.contains(predicate.replace(" ", "") + "(?,?)"), sql);
    }
}
