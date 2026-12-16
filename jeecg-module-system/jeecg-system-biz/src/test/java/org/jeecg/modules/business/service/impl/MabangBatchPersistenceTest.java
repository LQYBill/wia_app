package org.jeecg.modules.business.service.impl;

import org.jeecg.modules.business.domain.api.mabang.getorderlist.Order;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderListRequestBody;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.OrderStatus;
import org.jeecg.modules.business.entity.PlatformOrder;
import org.jeecg.modules.business.mapper.PlatformOrderMabangMapper;
import org.jeecg.modules.business.service.IPlatformOrderService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MabangBatchPersistenceTest {
    private final DataSource source = mock(DataSource.class);
    private final PlatformOrderMabangMapper mapper = mock(PlatformOrderMabangMapper.class);
    private final IPlatformOrderService orders = mock(IPlatformOrderService.class);
    private final PlatformOrderMabangServiceImpl service = new PlatformOrderMabangServiceImpl() {
        @Override
        List<Order> fetchSyncOrders(OrderListRequestBody request) {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return Arrays.stream(request.parameters().getString("platformOrderIds").split(","))
                    .map(MabangBatchPersistenceTest::completed).collect(Collectors.toList());
        }
    };

    MabangBatchPersistenceTest() {
        ReflectionTestUtils.setField(service, "platformOrderMabangMapper", mapper);
        ReflectionTestUtils.setField(service, "platformOrderService", orders);
        ReflectionTestUtils.setField(service, "orderBatches",
                new MabangOrderBatches(new DataSourceTransactionManager(source)));
    }

    private static Order completed(String id) {
        Order order = new Order();
        order.setPlatformOrderId(id);
        order.setIsNewOrder("2");
        order.setStatus(OrderStatus.Completed.getCode());
        return order;
    }

    private void existingOrders() {
        when(mapper.searchExistence(anyCollection())).thenAnswer(call -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            Collection<String> ids = call.getArgument(0);
            return ids.stream().map(id -> {
                PlatformOrder stored = new PlatformOrder();
                stored.setId(id);
                stored.setPlatformOrderId(id);
                stored.setErpStatus(OrderStatus.Shipped.getCode());
                return stored;
            }).collect(Collectors.toList());
        });
    }

    @Test
    void concurrentLookupDoesNotLoseOrdersAndLocksAtMost200AtATime() throws Exception {
        existingOrders();
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        List<String> ids = IntStream.range(0, 401).mapToObj(String::valueOf).collect(Collectors.toList());
        List<Integer> sizes = new ArrayList<>();
        Set<String> locked = new HashSet<>();
        doAnswer(call -> {
            List<String> keys = call.getArgument(0);
            sizes.add(keys.size());
            locked.addAll(keys);
            return null;
        }).when(orders).selectOrderDataForUpdate(anyList());
        assertEquals(401, service.syncOrdersFromMabang(ids).getInt("synced_order_number"));
        assertEquals(Arrays.asList(200, 200, 1), sizes);
        assertEquals(new HashSet<>(ids), locked);
        verify(connection, times(3)).commit();
    }

    @Test
    void updateFailureRollsBackInsteadOfReportingSuccess() throws Exception {
        existingOrders();
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        RuntimeException failure = new IllegalStateException("update failed");
        when(mapper.batchUpdateById(anyList())).thenThrow(failure);
        assertSame(failure, assertThrows(RuntimeException.class, () ->
                service.saveOrderFromMabang(Collections.singletonList(completed("1")))));
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void insertFailureRollsBackInsteadOfContinuing() throws Exception {
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        Order order = completed("2");
        order.setHasGoods("1");
        order.setOrderItems(Collections.emptyList());
        RuntimeException failure = new IllegalStateException("insert failed");
        when(mapper.insertOrdersFromMabang(anyList())).thenThrow(failure);
        assertSame(failure, assertThrows(RuntimeException.class, () ->
                service.saveOrderFromMabang(Collections.singletonList(order))));
        verify(connection).rollback();
        verify(connection, never()).commit();
    }
}
