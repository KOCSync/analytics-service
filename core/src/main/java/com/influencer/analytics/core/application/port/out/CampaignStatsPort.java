package com.influencer.analytics.core.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * campaign-service {@code GET /api/v1/stats/business/me}, {@code /koc/me} — gọi bằng JWT người xem.
 * Adapter ném OperationNotPermittedException (403) hoặc SourceUnavailableException (lỗi khác).
 */
public interface CampaignStatsPort {

    /** status = tên enum CampaignStatus (DRAFT, READY_TO_RECRUIT, ACTIVE, COMPLETED, CANCELLED). */
    record Campaign(UUID id, String name, String status, BigDecimal budget, Instant createdAt,
                    LocalDate startDate, LocalDate endDate) {
    }

    record Task(UUID taskId, UUID campaignId, UUID kocId) {
    }

    /** Lời mời của campaign — lệnh chi trả KOC theo lời mời (CAMPAIGN_INVITATION + invitationId). */
    record Invitation(UUID invitationId, UUID campaignId, UUID kocId) {
    }

    record BusinessData(List<Campaign> campaigns, List<Task> tasks, List<Invitation> invitations) {
        public BusinessData(List<Campaign> campaigns, List<Task> tasks) {
            this(campaigns, tasks, List.of());
        }
    }

    record Joined(UUID campaignId, String name, String status, LocalDate endDate, Instant joinedAt) {
    }

    record LatestScore(UUID campaignId, BigDecimal score, Instant computedAt) {
    }

    record KocData(List<Joined> joined, List<LatestScore> latestScores) {
    }

    BusinessData business(String bearerToken);

    KocData koc(String bearerToken);
}
