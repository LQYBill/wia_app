package org.jeecg.modules.business.service;

import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.jeecg.modules.business.entity.Shop;
import org.jeecg.modules.business.mapper.ClientMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class DisabledShopSyncServiceTest {
    @Test
    @SuppressWarnings("unchecked")
    void returnsInactiveShopsOnEveryRunButOnlyUpdatesNewlyDisabledShops() {
        IShopService shops = mock(IShopService.class);
        ClientMapper clients = mock(ClientMapper.class);
        DisabledShopSyncService service = new DisabledShopSyncService();
        ReflectionTestUtils.setField(service, "shopService", shops);
        ReflectionTestUtils.setField(service, "clientMapper", clients);
        LambdaQueryChainWrapper<Shop> query = mock(LambdaQueryChainWrapper.class, RETURNS_SELF);
        LambdaUpdateChainWrapper<Shop> update = mock(LambdaUpdateChainWrapper.class, RETURNS_SELF);
        when(shops.lambdaQuery()).thenReturn(query);
        when(shops.lambdaUpdate()).thenReturn(update);
        when(update.update()).thenReturn(true);

        Shop active = shop("A", "1");
        Shop inactive = shop("B", "0");
        List<Shop> matches = Arrays.asList(active, inactive);
        Set<String> names = new HashSet<>(Arrays.asList("A", "B"));
        when(query.list()).thenReturn(matches);

        assertEquals(matches, service.deactivate(names));
        active.setActive("0");
        assertEquals(matches, service.deactivate(names));

        verify(query, times(2)).in(any(), eq(names));
        verify(query, never()).eq(any(), any());
        verify(update).update();
        verify(clients).deactivateClientWithoutActiveShops("owner-A");
        verifyNoMoreInteractions(clients);
    }

    private Shop shop(String code, String active) {
        Shop shop = new Shop();
        shop.setId(code);
        shop.setErpCode(code);
        shop.setOwnerId("owner-" + code);
        shop.setActive(active);
        return shop;
    }
}
