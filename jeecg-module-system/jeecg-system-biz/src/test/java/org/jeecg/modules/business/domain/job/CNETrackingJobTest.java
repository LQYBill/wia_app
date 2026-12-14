package org.jeecg.modules.business.domain.job;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.jeecg.modules.business.domain.api.cne.CNEClient;
import org.jeecg.modules.business.entity.Parcel;
import org.jeecg.modules.business.entity.ParcelTrace;
import org.jeecg.modules.business.entity.PlatformOrder;
import org.jeecg.modules.business.mapper.*;
import org.jeecg.modules.business.service.impl.CNEParcelService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CNETrackingJobTest {
    @Test
    void trackingUpdateParsesBeforeTenantInterception() throws Exception {
        String path = "org/jeecg/modules/business/mapper/xml/CNETrackingMapper.xml";
        MybatisConfiguration config = new MybatisConfiguration();
        try (java.io.InputStream input = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(input);
            new XMLMapperBuilder(input, config, path, config.getSqlFragments()).parse();
        }
        String sql = config.getMappedStatement(CNETrackingMapper.class.getName() + ".assignTrackingNumber")
                .getBoundSql(Collections.emptyMap()).getSql();
        assertTrue(CCJSqlParserUtil.parse(sql) instanceof net.sf.jsqlparser.statement.update.Update);
    }

    private final CNEClient client = mock(CNEClient.class);
    private final CNETrackingMapper orders = mock(CNETrackingMapper.class);
    private final CNEParcelService parcels = mock(CNEParcelService.class);
    private final CNETrackingJob job = new CNETrackingJob();
    private final PlatformOrder order = new PlatformOrder();

    CNETrackingJobTest() {
        ReflectionTestUtils.setField(job, "client", client);
        ReflectionTestUtils.setField(job, "orders", orders);
        ReflectionTestUtils.setField(job, "parcels", parcels);
        order.setTrackingNumber("3A5V123");
    }

    @Test
    void persistentRateLimitStopsRemainingOrders() throws Exception {
        when(orders.page("")).thenReturn(java.util.Arrays.asList(order, order));
        when(client.lastMile("3A5V123")).thenThrow(new CNEClient.RateLimitException("GetTrackNumber"));
        assertThrows(org.quartz.JobExecutionException.class, () -> job.execute(null));
        verify(client, times(1)).lastMile("3A5V123");
        verifyNoInteractions(parcels);
    }

    @Test
    void preservesInternalAndQueriesLastMile() throws Exception {
        when(client.lastMile("3A5V123")).thenReturn("FINAL");
        when(orders.assignTrackingNumber(order, "3A5V123", "FINAL")).thenReturn(1);
        JsonNode response = new ObjectMapper().createObjectNode();
        when(client.track("FINAL")).thenReturn(response);
        assertTrue(job.sync(order));
        verify(parcels).save("3A5V123", "FINAL", response);
    }

    @Test
    void pendingAndConcurrentChangesSkipTracking() throws Exception {
        order.setInternalTrackingNumber("3A5V123");
        order.setTrackingNumber(null);
        when(client.lastMile("3A5V123")).thenReturn(null, "FINAL");
        assertFalse(job.sync(order));
        verifyNoInteractions(orders);
        assertFalse(job.sync(order));
        verify(client, never()).track(anyString());
        verifyNoInteractions(parcels);
    }

    @Test
    void existingNumberIsNotReplaced() throws Exception {
        order.setInternalTrackingNumber("3A5V123");
        order.setTrackingNumber("FINAL");
        assertTrue(job.sync(order));
        verify(client).track("FINAL");
        verify(client, never()).lastMile(anyString());
        verifyNoInteractions(orders);
    }

    @Test
    void repeatedEventsAreStoredOnce() throws Exception {
        ParcelMapper pm = mock(ParcelMapper.class);
        ParcelTraceMapper tm = mock(ParcelTraceMapper.class);
        Parcel p = new Parcel();
        p.setId("p");
        when(pm.searchByBillCode(anyList())).thenReturn(Collections.singletonList(p));
        String event = "{\"details\":\"Customs cleared\",\"date\":\"2026-12-01 10:11:12\",\"state\":2}";
        JsonNode response = new ObjectMapper().readTree("{\"trackingEventList\":[" + event + "," + event + "]}");
        CNEParcelService service = new CNEParcelService(pm, tm);
        service.save("3A5V123", "FINAL", response);
        org.mockito.ArgumentCaptor<ParcelTrace> trace = org.mockito.ArgumentCaptor.forClass(ParcelTrace.class);
        verify(tm).insert(trace.capture());
        assertEquals("Customs cleared", trace.getValue().getDescriptionEn());
        when(tm.selectByMainId("p")).thenReturn(Collections.singletonList(trace.getValue()));
        service.save("3A5V123", "FINAL", response);
        verify(tm, times(1)).insert(any(ParcelTrace.class));
        JsonNode correction = new ObjectMapper().readTree("{\"trackingEventList\":[" +
                event.replace("\"state\":2", "\"state\":3,\"place\":\"Paris\"") + "]}");
        service.save("3A5V123", "FINAL", correction);
        verify(tm).updateById(trace.getValue());
        assertEquals("End Delivered", trace.getValue().getScanType());
    }
}
