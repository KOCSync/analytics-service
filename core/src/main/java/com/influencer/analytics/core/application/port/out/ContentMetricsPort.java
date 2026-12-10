package com.influencer.analytics.core.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ContentMetricsPort {
    List<Metric> campaign(UUID campaignId, String bearerToken);

    record Metric(UUID id, String status, String platform, String externalPostId, Integer latestViewCount,
                  Integer latestLikeCount, Integer latestCommentCount, Instant latestFetchedAt) {}
}
