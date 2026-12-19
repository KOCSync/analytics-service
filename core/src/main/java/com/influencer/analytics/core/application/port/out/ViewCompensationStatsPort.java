package com.influencer.analytics.core.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ViewCompensationStatsPort {
    List<Settlement> settledByTasks(Collection<UUID> taskIds);

    record Settlement(UUID taskId, BigDecimal gross, Long views, Instant measuredAt) {}
}
