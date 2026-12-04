package org.jeecg.modules.business.controller.admin.shippingInvoice;

import org.jeecg.common.api.vo.Result;
import org.jeecg.modules.business.mapper.PlatformOrderMapper;
import org.jeecg.modules.business.service.PlatformOrderShippingInvoiceService;
import org.jeecg.modules.business.vo.Period;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InvoicePeriodControllerTest {
    private final InvoiceController controller = new InvoiceController();
    private final PlatformOrderShippingInvoiceService service = new PlatformOrderShippingInvoiceService();
    private final PlatformOrderMapper mapper = mock(PlatformOrderMapper.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "shippingInvoiceService", service);
        ReflectionTestUtils.setField(service, "platformOrderMapper", mapper);
    }

    @Test
    void returnsNoPackageWithoutQueryingOrdersWhenNoShopsAreSelected() {
        Result<?> response = controller.getValidPeriod(Collections.emptyList());

        assertFalse(response.isSuccess());
        assertEquals("No package in the selected period", response.getMessage());
        verifyNoInteractions(mapper);
    }

    @Test
    void returnsTheShippingPeriodForTheSelectedShops() {
        List<String> shopIds = Collections.singletonList("shop-1");
        Date earliest = new Date(1_000L);
        Date latest = new Date(2_000L);
        when(mapper.findEarliestUninvoicedPlatformOrder(shopIds)).thenReturn(earliest);
        when(mapper.findLatestUninvoicedPlatformOrder(shopIds)).thenReturn(latest);

        Result<?> response = controller.getValidPeriod(shopIds);

        assertTrue(response.isSuccess());
        assertEquals(new Period(earliest, latest, ""), response.getResult());
    }
}
