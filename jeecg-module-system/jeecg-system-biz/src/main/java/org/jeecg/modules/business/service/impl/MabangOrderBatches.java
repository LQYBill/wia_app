package org.jeecg.modules.business.service.impl;

import com.google.common.collect.Lists;
import lombok.extern.slf4j.Slf4j;
import org.jeecg.modules.business.domain.api.mabang.getorderlist.Order;
import org.jeecg.modules.business.service.IPlatformOrderMabangService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;

/** Only the local database write is retried, never a remote Mabang operation. */
@Component
@Slf4j
class MabangOrderBatches {
    private final TransactionTemplate transaction;

    MabangOrderBatches(PlatformTransactionManager manager) {
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    void write(List<Order> orders, Consumer<List<Order>> persist) {
        int committed = 0;
        for (List<Order> batch : Lists.partition(orders, IPlatformOrderMabangService.ORDER_BATCH_SIZE)) {
            for (int attempt = 1; ; attempt++) {
                try {
                    transaction.executeWithoutResult(status -> persist.accept(batch));
                    break;
                } catch (RuntimeException failure) {
                    if (attempt >= 3 || !isLockConflict(failure)) {
                        log.error("Mabang write failed after {} committed orders, batch size={}, first order={}",
                                committed, batch.size(), batch.get(0).getPlatformOrderId(), failure);
                        throw failure;
                    }
                    log.warn("Retrying Mabang write after rollback, offset={}, attempt={}", committed, attempt + 1);
                    try {
                        Thread.sleep(250L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        failure.addSuppressed(interrupted);
                        throw failure;
                    }
                }
            }
            committed += batch.size();
        }
    }

    private static boolean isLockConflict(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException) {
                int code = ((SQLException) cause).getErrorCode();
                if (code == 1205 || code == 1213) return true;
            }
        }
        return false;
    }
}
