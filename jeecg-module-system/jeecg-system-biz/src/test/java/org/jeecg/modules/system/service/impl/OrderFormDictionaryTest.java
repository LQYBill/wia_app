package org.jeecg.modules.system.service.impl;

import org.jeecg.common.system.api.ISysBaseAPI;
import org.jeecg.modules.system.mapper.SysDictMapper;
import org.jeecg.modules.system.security.DictQueryBlackListHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class OrderFormDictionaryTest {
    private final SysDictServiceImpl service = spy(new SysDictServiceImpl());
    private final SysDictMapper mapper = mock(SysDictMapper.class);

    @BeforeEach
    void setUp() {
        DictQueryBlackListHandler guard = mock(DictQueryBlackListHandler.class);
        when(guard.isPass(anyString())).thenReturn(true);
        ReflectionTestUtils.setField(service, "dictQueryBlackListHandler", guard);
        ReflectionTestUtils.setField(service, "sysBaseAPI", mock(ISysBaseAPI.class));
        ReflectionTestUtils.setField(service, "sysDictMapper", mapper);
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void orderFormSkipsOnlyLargeOptionLists() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
            "/app/online/cgform/api/getFormItem/40289fb48eecac03018eecac111e000f");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertTrue(service.queryTableDictItemsByCode("platform_order", "platform_order_id", "id").isEmpty());
        assertTrue(service.queryTableDictItemsByCode("sku", "erp_code", "id").isEmpty());
        verifyNoInteractions(mapper);
        service.queryTableDictItemsByCode("shop", "erp_code", "id");
        verify(mapper).queryTableDictWithFilter("shop", "erp_code", "id", null);
        request.setRequestURI("/app/online/cgform/api/getFormItem/other");
        service.queryTableDictItemsByCode("sku", "erp_code", "id");
        verify(mapper).queryTableDictWithFilter("sku", "erp_code", "id", null);
    }

    @Test
    void remoteSearchAlwaysUsesBoundedQuery() {
        doReturn(Collections.emptyList()).when(service).queryLittleTableDictItems(
            anyString(), anyString(), anyString(), isNull(), anyString(), anyInt());
        service.loadDict("sku,erp_code,id", "ABC", null);
        service.loadDict("platform_order,platform_order_id,id", "123", 99999);
        service.loadDict("sku,erp_code,id", "ABC", 10);
        assertTrue(service.loadDict("sku,erp_code,id", " ", null).isEmpty());
        verify(service).queryLittleTableDictItems("sku", "erp_code", "id", null, "ABC", 20);
        verify(service).queryLittleTableDictItems("platform_order", "platform_order_id", "id", null, "123", 20);
        verify(service).queryLittleTableDictItems("sku", "erp_code", "id", null, "ABC", 10);
    }
}
