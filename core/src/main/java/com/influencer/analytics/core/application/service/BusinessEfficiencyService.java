package com.influencer.analytics.core.application.service;

import com.influencer.analytics.core.application.port.in.OverviewUseCase;
import com.influencer.analytics.core.application.port.out.ContentMetricsPort;
import com.influencer.analytics.core.application.port.out.ContentMetricsPort.Metric;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import com.influencer.analytics.core.domain.Viewer;
import java.time.Instant;
import java.util.*;

public final class BusinessEfficiencyService {
    private final OverviewUseCase overview;
    private final ContentMetricsPort content;

    public BusinessEfficiencyService(OverviewUseCase overview, ContentMetricsPort content) {
        this.overview = overview;
        this.content = content;
    }

    public List<Row> compare(Viewer viewer, List<UUID> campaignIds) {
        var campaigns = overview.business(viewer, 1).campaigns();
        return campaigns.stream()
                .filter(c -> campaignIds == null || campaignIds.contains(c.campaignId()))
                .limit(6)
                .map(c -> row(viewer.bearerToken(), c))
                .toList();
    }

    private Row row(String token, OverviewUseCase.CampaignSpend campaign) {
        var id = campaign.campaignId();
        var name = campaign.name();
        var paid = campaign.actualSpent();
        List<Metric> posts;
        try {
            posts = content.campaign(id, token);
        } catch (SourceUnavailableException e) {
            return new Row(id, name, paid, null, null, null, null, null, null, null);
        }

        Map<String, Metric> unique = new HashMap<>();
        Comparator<Metric> byTime = Comparator.comparing(Metric::latestFetchedAt,
                Comparator.nullsFirst(Comparator.naturalOrder()));
        for (Metric post : posts) {
            if (!"VERIFIED".equalsIgnoreCase(post.status())) continue;
            String key = post.platform() != null && post.externalPostId() != null
                    && !post.externalPostId().isBlank()
                    ? post.platform() + ":" + post.externalPostId() : post.id().toString();
            unique.merge(key, post, (a, b) -> byTime.compare(a, b) >= 0 ? a : b);
        }

        long views = 0;
        long interactions = 0;
        int withViews = 0;
        int withInteractions = 0;
        int withBoth = 0;
        Instant oldest = null;
        for (Metric post : unique.values()) {
            boolean hasViews = post.latestViewCount() != null;
            boolean hasInteractions = post.latestLikeCount() != null && post.latestCommentCount() != null;
            if (hasViews) {
                views += post.latestViewCount();
                withViews++;
            }
            if (hasInteractions) {
                interactions += (long) post.latestLikeCount() + post.latestCommentCount();
                withInteractions++;
            }
            if (hasViews && hasInteractions) withBoth++;
            Instant at = post.latestFetchedAt();
            if (at != null && (oldest == null || at.isBefore(oldest))) oldest = at;
        }
        int total = unique.size();
        boolean usedPayment = paid != null && paid > 0;
        return new Row(id, name, paid, withViews == 0 ? null : views, withInteractions == 0 ? null : interactions,
                usedPayment && views > 0 && withViews == total ? paid * 1000.0 / views : null,
                usedPayment && interactions > 0 && withInteractions == total ? paid.doubleValue() / interactions : null,
                total, withBoth, oldest);
    }

    public record Row(UUID campaignId, String campaignName, Long paid, Long views, Long interactions,
                      Double costPerThousandViews, Double costPerInteraction, Integer posts,
                      Integer postsWithMetrics, Instant fetchedAt) {}
}
