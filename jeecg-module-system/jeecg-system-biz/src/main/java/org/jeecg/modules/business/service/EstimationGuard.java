package org.jeecg.modules.business.service;

import org.jeecg.common.api.vo.Result;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** At most one active invoice estimate per signed-in user in this application instance. */
@Component
public class EstimationGuard {
    private final Set<String> active = ConcurrentHashMap.newKeySet();

    public boolean tryStart(String userId) {
        return userId != null && !userId.trim().isEmpty() && active.add(userId);
    }

    public void finish(String userId) {
        active.remove(userId);
    }

    public static Result<?> busy() {
        return Result.error("An invoice estimate is already running. Please retry when it finishes.");
    }
}
