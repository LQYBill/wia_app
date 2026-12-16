package org.jeecg.modules.business.service.impl;

import org.jeecg.modules.business.domain.api.mabang.getorderlist.Order;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MabangOrderBatchesTest {
    private final DataSource source = mock(DataSource.class);
    private final DataSourceTransactionManager manager = new DataSourceTransactionManager(source);
    private final MabangOrderBatches batches = new MabangOrderBatches(manager);

    @Test
    void commitsEachBatchIndependentlyEvenInsideAnOuterTransaction() throws Exception {
        Connection outer = mock(Connection.class);
        Connection first = mock(Connection.class);
        Connection second = mock(Connection.class);
        Connection tail = mock(Connection.class);
        when(source.getConnection()).thenReturn(outer, first, second, tail);
        List<Integer> sizes = new ArrayList<>();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            batches.write(Collections.nCopies(401, new Order()), batch -> sizes.add(batch.size()));
            status.setRollbackOnly();
        });
        assertEquals(Arrays.asList(200, 200, 1), sizes);
        InOrder order = inOrder(first, second, tail, outer);
        order.verify(first).commit();
        order.verify(second).commit();
        order.verify(tail).commit();
        order.verify(outer).rollback();
    }

    @Test
    void rollsBackFailedBatchAndStopsBeforeNextBatch() throws Exception {
        Connection first = mock(Connection.class);
        Connection second = mock(Connection.class);
        when(source.getConnection()).thenReturn(first, second);
        AtomicInteger calls = new AtomicInteger();
        RuntimeException failure = new RuntimeException(new SQLException("duplicate", "23000", 1062));
        assertSame(failure, assertThrows(RuntimeException.class, () ->
                batches.write(Collections.nCopies(401, new Order()), batch -> {
                    if (calls.incrementAndGet() == 2) throw failure;
                })));
        assertEquals(2, calls.get());
        verify(first).commit();
        verify(second).rollback();
        verify(second, never()).commit();
    }

    @Test
    void retriesOnlyTheConflictingBatchAfterRollback() throws Exception {
        Connection first = mock(Connection.class);
        Connection failed = mock(Connection.class);
        Connection retried = mock(Connection.class);
        when(source.getConnection()).thenReturn(first, failed, retried);
        List<Integer> sizes = new ArrayList<>();
        batches.write(Collections.nCopies(201, new Order()), batch -> {
            sizes.add(batch.size());
            if (sizes.size() == 2) throw new RuntimeException(new SQLException("timeout", "HY000", 1205));
        });
        assertEquals(Arrays.asList(200, 1, 1), sizes);
        InOrder order = inOrder(first, failed, retried);
        order.verify(first).commit();
        order.verify(failed).rollback();
        order.verify(retried).commit();
    }

    @Test
    void persistentDeadlockStopsAfterThreeRollbacks() throws Exception {
        Connection connection = mock(Connection.class);
        when(source.getConnection()).thenReturn(connection);
        RuntimeException failure = new RuntimeException(new SQLException("deadlock", "40001", 1213));
        assertSame(failure, assertThrows(RuntimeException.class, () ->
                batches.write(Collections.singletonList(new Order()), batch -> { throw failure; })));
        verify(connection, times(3)).rollback();
        verify(connection, never()).commit();
    }
}
