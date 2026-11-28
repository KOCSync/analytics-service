package com.influencer.analytics.core.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** payment-service {@code /api/v1/internal/stats/payouts/**} (X-Internal-Secret). Lỗi → SourceUnavailableException. */
public interface PayoutStatsPort {

    /** status = PENDING / PROCESSING / SUCCEEDED / FAILED / CANCELLED / REVERSED. amount VND. */
    record Payout(UUID id, String sourceId, UUID recipientKocId, long amount, String status,
                  Instant createdAt, Instant completedAt) {
    }

    /** Lệnh chi SUCCEEDED theo nguồn; adapter tự chia lô. */
    List<Payout> succeededBySource(String sourceType, Collection<String> sourceIds);

    List<Payout> byKoc(UUID kocId);
}
