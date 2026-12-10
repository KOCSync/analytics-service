package com.influencer.analytics.core.application.service;

import com.influencer.analytics.core.application.port.in.OverviewUseCase;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort;
import com.influencer.analytics.core.application.port.out.ContentMetricsPort;
import com.influencer.analytics.core.application.port.out.ContentMetricsPort.Metric;
import com.influencer.analytics.core.application.port.out.ViewCompensationStatsPort;
import com.influencer.analytics.core.application.port.out.ViewCompensationStatsPort.Settlement;
import com.influencer.analytics.core.domain.OperationNotPermittedException;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import com.influencer.analytics.core.domain.Viewer;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class BusinessEfficiencyService {
    private final OverviewUseCase overview;
    private final ContentMetricsPort content;
    private final CampaignStatsPort campaigns;
    private final ViewCompensationStatsPort simulation;

    public BusinessEfficiencyService(OverviewUseCase overview, ContentMetricsPort content,
                                     CampaignStatsPort campaigns, ViewCompensationStatsPort simulation) {
        this.overview = overview;
        this.content = content;
        this.campaigns = campaigns;
        this.simulation = simulation;
    }

    public List<Row> compare(Viewer viewer, List<UUID> campaignIds, CostBasis basis) {
        if (viewer == null || !viewer.isBusiness()) {
            throw new OperationNotPermittedException("Chỉ tài khoản doanh nghiệp đã có hồ sơ xem được số liệu này");
        }
        if (basis == CostBasis.SIMULATED) {
            return compareSimulations(viewer.bearerToken(), campaignIds);
        }
        return overview.business(viewer, 1).campaigns().stream()
                .filter(c -> campaignIds == null || campaignIds.contains(c.campaignId()))
                .limit(6)
                .map(c -> actualRow(viewer.bearerToken(), c))
                .toList();
    }

    private List<Row> compareSimulations(String token, List<UUID> campaignIds) {
        var data = campaigns.business(token);
        var selected = data.campaigns().stream()
                .filter(c -> OverviewService.OPENED.contains(c.status()))
                .filter(c -> campaignIds == null || campaignIds.contains(c.id()))
                .limit(6)
                .toList();
        Set<UUID> selectedIds = selected.stream().map(CampaignStatsPort.Campaign::id).collect(Collectors.toSet());
        Map<UUID, UUID> campaignByTask = new HashMap<>();
        for (var task : data.tasks()) {
            if (selectedIds.contains(task.campaignId())) {
                campaignByTask.put(task.taskId(), task.campaignId());
            }
        }
        List<Settlement> settlements;
        try {
            settlements = campaignByTask.isEmpty() ? List.of() : simulation.settledByTasks(campaignByTask.keySet());
        } catch (SourceUnavailableException e) {
            return selected.stream().map(c -> simulationRow(c, null)).toList();
        }
        Set<UUID> seenTasks = new HashSet<>();
        var byCampaign = settlements.stream()
                .filter(settlement -> campaignByTask.containsKey(settlement.taskId()) && seenTasks.add(settlement.taskId()))
                .collect(Collectors.groupingBy(settlement -> campaignByTask.get(settlement.taskId())));
        return selected.stream().map(c -> simulationRow(c, byCampaign.getOrDefault(c.id(), List.of()))).toList();
    }

    private Row simulationRow(CampaignStatsPort.Campaign campaign, List<Settlement> settlements) {
        if (settlements == null || settlements.isEmpty()) {
            return new Row(campaign.id(), campaign.name(), null, null, null, null, null,
                    null, null, null, null, null, settlements == null ? null : 0, null);
        }
        var measured = settlements.stream().filter(settlement -> settlement.views() != null).toList();
        BigDecimal cost = settlements.stream().map(Settlement::gross).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal measuredCost = measured.stream().map(Settlement::gross).reduce(BigDecimal.ZERO, BigDecimal::add);
        long views = measured.stream().mapToLong(Settlement::views).sum();
        Instant oldest = measured.stream().map(Settlement::measuredAt).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        return new Row(campaign.id(), campaign.name(), null, measured.isEmpty() ? null : views, null,
                views > 0 ? measuredCost.doubleValue() * 1000 / views : null, null, null, null, oldest,
                cost, measured.isEmpty() ? null : measuredCost, settlements.size(), measured.size());
    }

    private Row actualRow(String token, OverviewUseCase.CampaignSpend campaign) {
        var id = campaign.campaignId();
        var name = campaign.name();
        var paid = campaign.actualSpent();
        BigDecimal cost = campaign.payoutCost() == null ? null : BigDecimal.valueOf(campaign.payoutCost());
        List<Metric> posts;
        try {
            posts = content.campaign(id, token);
        } catch (SourceUnavailableException e) {
            return new Row(id, name, paid, null, null, null, null, null, null, null, cost, null, null, null);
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
            boolean hasViews = post.latestViewCount() != null && post.latestViewCount() >= 0;
            boolean hasInteractions = post.latestLikeCount() != null && post.latestLikeCount() >= 0
                    && post.latestCommentCount() != null && post.latestCommentCount() >= 0;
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
        boolean usedPayment = cost != null && cost.signum() > 0;
        BigDecimal measuredCost = usedPayment && total > 0 && withViews == total ? cost : null;
        return new Row(id, name, paid, withViews == 0 ? null : views, withInteractions == 0 ? null : interactions,
                measuredCost != null && views > 0 ? measuredCost.doubleValue() * 1000 / views : null,
                usedPayment && interactions > 0 && withInteractions == total ? cost.doubleValue() / interactions : null,
                total, withBoth, oldest, cost, measuredCost, null, null);
    }

    public enum CostBasis { ACTUAL, SIMULATED }

    public record Row(UUID campaignId, String campaignName, Long paid, Long views, Long interactions,
                      Double costPerThousandViews, Double costPerInteraction, Integer posts,
                      Integer postsWithMetrics, Instant fetchedAt, BigDecimal cost, BigDecimal costForViews,
                      Integer settledTasks, Integer settledTasksWithViews) {}
}
