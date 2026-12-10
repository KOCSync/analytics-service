package com.influencer.analytics.core.application.service;

import com.influencer.analytics.core.application.port.in.OverviewUseCase.BusinessOverview;
import com.influencer.analytics.core.application.port.in.OverviewUseCase.KocOverview;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort.Campaign;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort.Joined;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort.LatestScore;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort.Task;
import com.influencer.analytics.core.application.port.out.PayoutStatsPort;
import com.influencer.analytics.core.application.port.out.PayoutStatsPort.Payout;
import com.influencer.analytics.core.application.port.out.ViewCompensationStatsPort.Settlement;
import com.influencer.analytics.core.application.service.BusinessEfficiencyService.CostBasis;
import com.influencer.analytics.core.domain.OperationNotPermittedException;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import com.influencer.analytics.core.domain.Viewer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OverviewServiceTest {

    /** 2026-11-29 10:00 giờ VN. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T03:00:00Z"), ZoneOffset.UTC);
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final UUID BIZ = UUID.randomUUID();
    private static final UUID KOC = UUID.randomUUID();
    private static final UUID C_ACTIVE = UUID.randomUUID();
    private static final UUID C_DONE = UUID.randomUUID();
    private static final UUID C_DRAFT = UUID.randomUUID();
    private static final UUID C_CANCEL = UUID.randomUUID();
    private static final UUID T1 = UUID.randomUUID();
    private static final UUID T2 = UUID.randomUUID();
    private static final UUID T3 = UUID.randomUUID();

    private final FakeCampaigns campaigns = new FakeCampaigns();
    private final FakePayouts payouts = new FakePayouts();
    private final OverviewService service = new OverviewService(campaigns, payouts, CLOCK, VN, "CAMPAIGN_TASK",
            Duration.ofMinutes(5));

    private final Viewer business = new Viewer(UUID.randomUUID(), "business", BIZ, null, "tok-b");
    private final Viewer koc = new Viewer(UUID.randomUUID(), "koc", null, KOC, "tok-k");

    private static Instant at(String iso) {
        return Instant.parse(iso);
    }

    private void businessData() {
        campaigns.business = new CampaignStatsPort.BusinessData(List.of(
                new Campaign(C_ACTIVE, "Trắng da", "ACTIVE", new BigDecimal("10000000"), at("2026-10-05T02:00:00Z"), null, null),
                new Campaign(C_DONE, "Son", "COMPLETED", new BigDecimal("5000000"), at("2026-11-02T02:00:00Z"), null, null),
                new Campaign(C_DRAFT, "Nháp", "DRAFT", null, at("2026-11-03T02:00:00Z"), null, null),
                new Campaign(C_CANCEL, "Huỷ", "CANCELLED", null, at("2026-11-04T02:00:00Z"), null, null)),
                List.of(new Task(T1, C_ACTIVE, KOC), new Task(T2, C_ACTIVE, KOC), new Task(T3, C_DONE, KOC)));
        payouts.bySource = List.of(
                new Payout(UUID.randomUUID(), T1.toString(), KOC, 1_000_000, "SUCCEEDED", null, at("2026-10-20T02:00:00Z")),
                new Payout(UUID.randomUUID(), T3.toString(), KOC, 2_000_000, "SUCCEEDED", null, at("2026-11-10T02:00:00Z")),
                // 31/10 20:00 UTC = 01/11 03:00 giờ VN → tháng 11
                new Payout(UUID.randomUUID(), T2.toString(), KOC, 500_000, "SUCCEEDED", null, at("2026-10-31T20:00:00Z")),
                new Payout(UUID.randomUUID(), "task-khac", KOC, 9_999_999, "SUCCEEDED", null, at("2026-11-10T02:00:00Z")));
    }

    @Test
    void businessActualSpendCampaignsAndMonthlySeries() {
        businessData();

        BusinessOverview o = service.business(business, 3);

        assertThat(campaigns.tokens).containsExactly("tok-b");
        assertThat(payouts.askedSourceType).isEqualTo("CAMPAIGN_TASK");
        assertThat(payouts.askedIds).containsExactlyInAnyOrder(T1.toString(), T2.toString(), T3.toString());
        assertThat(o.totals().adSpend()).isEqualTo(3_500_000);
        assertThat(o.totals().campaignsOpened()).isEqualTo(2);
        assertThat(o.totals().successfulOrders()).isZero();
        assertThat(o.ordersTracked()).isFalse();
        assertThat(o.campaignsByStatus()).containsEntry("ACTIVE", 1).containsEntry("COMPLETED", 1)
                .containsEntry("READY_TO_RECRUIT", 0).doesNotContainKeys("DRAFT", "CANCELLED");
        assertThat(o.campaigns()).extracting(c -> c.name() + "=" + c.actualSpent())
                .containsExactly("Trắng da=1500000", "Son=2000000");
        assertThat(o.series()).extracting(m -> m.month() + ":" + m.adSpend() + ":" + m.campaignsOpened())
                .containsExactly("2026-09:0:0", "2026-10:1000000:1", "2026-11:2500000:1");
        assertThat(o.from()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(o.unavailable()).isEmpty();
    }

    @Test
    void businessActualSpendIncludesPayoutsByInvitation() {
        UUID inv = UUID.randomUUID();
        campaigns.business = new CampaignStatsPort.BusinessData(List.of(
                new Campaign(C_ACTIVE, "Trắng da", "ACTIVE", new BigDecimal("10000000"), at("2026-10-05T02:00:00Z"), null, null)),
                List.of(new Task(T1, C_ACTIVE, KOC)),
                List.of(new CampaignStatsPort.Invitation(inv, C_ACTIVE, KOC)));
        payouts.byType = Map.of(
                "CAMPAIGN_TASK", List.of(new Payout(UUID.randomUUID(), T1.toString(), KOC, 1_000_000, "SUCCEEDED", null,
                        at("2026-10-20T02:00:00Z"))),
                "CAMPAIGN_INVITATION", List.of(
                        new Payout(UUID.randomUUID(), inv.toString(), KOC, 300_000, "SUCCEEDED", null,
                                at("2026-11-10T02:00:00Z")),
                        new Payout(UUID.randomUUID(), "loi-moi-khac", KOC, 9_999_999, "SUCCEEDED", null,
                                at("2026-11-10T02:00:00Z"))));

        BusinessOverview o = service.business(business, 3);

        assertThat(payouts.askedSourceType).isEqualTo("CAMPAIGN_INVITATION");
        assertThat(payouts.askedIds).containsExactly(inv.toString());
        assertThat(o.totals().adSpend()).isEqualTo(1_300_000);
        assertThat(o.campaigns()).extracting(c -> c.name() + "=" + c.actualSpent()).containsExactly("Trắng da=1300000");
        assertThat(o.series()).extracting(m -> m.month() + ":" + m.adSpend())
                .containsExactly("2026-09:0", "2026-10:1000000", "2026-11:300000");
        assertThat(o.payouts()).extracting(p -> p.campaignName() + ":" + p.amount())
                .containsExactly("Trắng da:300000", "Trắng da:1000000");
    }

    @Test
    void comparesActualPayoutsWithLatestUniqueVerifiedPosts() {
        businessData();
        var paid = payouts.bySource.getFirst();
        var withFee = new Payout(paid.id(), paid.sourceId(), paid.recipientKocId(), paid.amount(), 150_000,
                paid.status(), paid.createdAt(), paid.completedAt());
        payouts.bySource = List.of(withFee, payouts.bySource.get(1), payouts.bySource.get(2));
        var efficiency = new BusinessEfficiencyService(service, (campaignId, token) -> {
            assertThat(token).isEqualTo("tok-b");
            if (campaignId.equals(C_DONE)) {
                return List.of(new com.influencer.analytics.core.application.port.out.ContentMetricsPort.Metric(
                        UUID.randomUUID(), "VERIFIED", "YOUTUBE", "partial", null, 10, 5, CLOCK.instant()));
            }
            return List.of(
                    new com.influencer.analytics.core.application.port.out.ContentMetricsPort.Metric(
                            UUID.randomUUID(), "VERIFIED", "TIKTOK", "same", 1000, 70, 30, CLOCK.instant()),
                    new com.influencer.analytics.core.application.port.out.ContentMetricsPort.Metric(
                            UUID.randomUUID(), "VERIFIED", "TIKTOK", "same", 500, 35, 15, CLOCK.instant().minusSeconds(60)),
                    new com.influencer.analytics.core.application.port.out.ContentMetricsPort.Metric(
                            UUID.randomUUID(), "INVALID", "TIKTOK", "excluded", 2000, 80, 20, CLOCK.instant()));
        }, campaigns, ids -> { throw new AssertionError("Actual comparison requested simulation settlements"); });
        var rows = efficiency.compare(business, List.of(C_ACTIVE, C_DONE, C_DRAFT), CostBasis.ACTUAL);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).paid()).isEqualTo(1_500_000L);
        assertThat(rows.get(0).posts()).isEqualTo(1);
        assertThat(rows.get(0).cost()).isEqualByComparingTo("1650000");
        assertThat(rows.get(0).costPerThousandViews()).isEqualTo(1_650_000.0);
        assertThat(rows.get(0).costPerInteraction()).isEqualTo(16_500.0);
        assertThat(rows.get(1).costPerThousandViews()).isNull();
        assertThat(rows.get(1).postsWithMetrics()).isZero();
    }

    @Test
    void simulatedRatioUsesOnlyTheCostForTasksWithLockedViews() {
        businessData();
        payouts.fail = true;
        var measured = new Settlement(T1, new BigDecimal("800"), 2000L, CLOCK.instant());
        var efficiency = new BusinessEfficiencyService(service,
                (id, token) -> { throw new AssertionError("Simulation comparison requested live post metrics"); },
                campaigns, ids -> {
                    assertThat(ids).containsExactlyInAnyOrder(T1, T2);
                    return List.of(measured, measured, new Settlement(T2, new BigDecimal("200"), null, null),
                            new Settlement(T3, new BigDecimal("9000"), 100L, CLOCK.instant()));
                });

        var row = efficiency.compare(business, List.of(C_ACTIVE, C_DRAFT), CostBasis.SIMULATED).getFirst();

        assertThat(row.campaignId()).isEqualTo(C_ACTIVE);
        assertThat(row.cost()).isEqualByComparingTo("1000");
        assertThat(row.costForViews()).isEqualByComparingTo("800");
        assertThat(row.views()).isEqualTo(2000);
        assertThat(row.costPerThousandViews()).isEqualTo(400);
        assertThat(row.costPerInteraction()).isNull();
        assertThat(row.settledTasks()).isEqualTo(2);
        assertThat(row.settledTasksWithViews()).isEqualTo(1);
    }

    @Test
    void simulationDistinguishesNoSettlementsAndUnavailableSource() {
        businessData();
        var empty = new BusinessEfficiencyService(service, (id, token) -> List.of(), campaigns, ids -> List.of());
        var unavailable = new BusinessEfficiencyService(service, (id, token) -> List.of(), campaigns, ids -> {
            throw new SourceUnavailableException("payment", "simulation disabled", null);
        });
        var zeroViews = new BusinessEfficiencyService(service, (id, token) -> List.of(), campaigns,
                ids -> List.of(new Settlement(T1, new BigDecimal("80"), 0L, CLOCK.instant())));

        assertThat(empty.compare(business, List.of(C_ACTIVE), CostBasis.SIMULATED).getFirst().settledTasks()).isZero();
        assertThat(unavailable.compare(business, List.of(C_ACTIVE), CostBasis.SIMULATED).getFirst().settledTasks()).isNull();
        var row = zeroViews.compare(business, List.of(C_ACTIVE), CostBasis.SIMULATED).getFirst();
        assertThat(row.views()).isZero();
        assertThat(row.costPerThousandViews()).isNull();
    }

    @Test
    void businessReadsCurrentPayoutsOnEveryRequest() {
        businessData();
        payouts.fail = true;

        BusinessOverview o = service.business(business, 6);

        assertThat(o.totals().adSpend()).isNull();
        assertThat(o.totals().campaignsOpened()).isEqualTo(2);
        assertThat(o.campaigns()).allMatch(c -> c.actualSpent() == null);
        assertThat(o.unavailable()).containsExactly("payment");

        payouts.fail = false;
        assertThat(service.business(business, 6).totals().adSpend()).isEqualTo(3_500_000);
        payouts.bySource = List.of(new Payout(UUID.randomUUID(), T1.toString(), KOC, 5_000_000,
                "SUCCEEDED", null, at("2026-11-10T02:00:00Z")));
        assertThat(service.business(business, 6).totals().adSpend()).isEqualTo(5_000_000);
    }

    @Test
    void businessCampaignDown_nothingButUnavailable() {
        campaigns.fail = true;

        BusinessOverview o = service.business(business, 6);

        assertThat(o.totals().adSpend()).isNull();
        assertThat(o.totals().campaignsOpened()).isNull();
        assertThat(o.series()).hasSize(6).allMatch(m -> m.adSpend() == null && m.campaignsOpened() == null);
        assertThat(o.unavailable()).containsExactly("campaign");
        assertThat(payouts.askedIds).isNull();
    }

    @Test
    void kocJoinedEarnedPendingAndSixMonthAverage() {
        UUID oldDone = UUID.randomUUID();
        UUID futureEnd = UUID.randomUUID();
        campaigns.koc = new CampaignStatsPort.KocData(List.of(
                new Joined(C_ACTIVE, "Trắng da", "ACTIVE", null, at("2026-10-01T02:00:00Z")),
                new Joined(C_DONE, "Son", "COMPLETED", LocalDate.of(2026, 9, 30), at("2026-08-01T02:00:00Z")),
                new Joined(oldDone, "Cũ", "COMPLETED", LocalDate.of(2026, 3, 1), at("2026-02-01T02:00:00Z")),
                new Joined(futureEnd, "Chưa tới", "COMPLETED", LocalDate.of(2026, 12, 31), at("2026-11-01T02:00:00Z")),
                new Joined(C_CANCEL, "Huỷ", "CANCELLED", LocalDate.of(2026, 11, 1), at("2026-11-02T02:00:00Z"))),
                List.of(new LatestScore(C_DONE, new BigDecimal("80"), null),
                        new LatestScore(C_ACTIVE, new BigDecimal("50"), null),      // chưa COMPLETED
                        new LatestScore(oldDone, new BigDecimal("10"), null),       // quá 6 tháng
                        new LatestScore(futureEnd, new BigDecimal("10"), null),     // end_date sau hôm nay
                        new LatestScore(C_CANCEL, new BigDecimal("10"), null)));
        payouts.byKoc = List.of(
                new Payout(UUID.randomUUID(), "t", KOC, 1_000_000, "SUCCEEDED", null, at("2026-11-05T02:00:00Z")),
                new Payout(UUID.randomUUID(), "t", KOC, 300_000, "PROCESSING", at("2026-11-20T02:00:00Z"), null),
                new Payout(UUID.randomUUID(), "t", KOC, 200_000, "PENDING", at("2026-11-21T02:00:00Z"), null),
                new Payout(UUID.randomUUID(), "t", KOC, 700_000, "FAILED", at("2026-11-21T02:00:00Z"), null),
                new Payout(UUID.randomUUID(), "t", KOC, 400_000, "SUCCEEDED", null, at("2026-09-05T02:00:00Z")));

        KocOverview o = service.koc(koc, 3);

        assertThat(payouts.askedKoc).isEqualTo(KOC);
        assertThat(o.totals().campaignsJoined()).isEqualTo(4);
        assertThat(o.totals().earned()).isEqualTo(1_400_000);
        assertThat(o.totals().pendingPayout()).isEqualTo(500_000);
        assertThat(o.totals().avgScore()).isEqualByComparingTo("80.0");
        assertThat(o.totals().scoredCampaigns()).isEqualTo(1);
        assertThat(o.scores()).extracting(s -> s.name()).containsExactly("Son");
        assertThat(o.series()).extracting(m -> m.month() + ":" + m.earned() + ":" + m.campaignsJoined())
                .containsExactly("2026-09:400000:0", "2026-10:0:1", "2026-11:1000000:1");
    }

    @Test
    void kocNoScoredCampaign_avgNull_paymentDown_earnedNull() {
        campaigns.koc = new CampaignStatsPort.KocData(List.of(), List.of());
        payouts.fail = true;

        KocOverview o = service.koc(koc, 6);

        assertThat(o.totals().avgScore()).isNull();
        assertThat(o.totals().scoredCampaigns()).isZero();
        assertThat(o.totals().earned()).isNull();
        assertThat(o.unavailable()).containsExactly("payment");
    }

    @Test
    void wrongRoleRefused() {
        assertThatThrownBy(() -> service.business(koc, 6)).isInstanceOf(OperationNotPermittedException.class);
        assertThatThrownBy(() -> service.koc(business, 6)).isInstanceOf(OperationNotPermittedException.class);
        assertThatThrownBy(() -> service.koc(new Viewer(UUID.randomUUID(), "koc", null, null, "t"), 6))
                .isInstanceOf(OperationNotPermittedException.class);
    }

    @Test
    void monthsClampedTo1And24() {
        campaigns.koc = new CampaignStatsPort.KocData(List.of(), List.of());
        assertThat(service.koc(koc, 0).series()).hasSize(1);
        assertThat(service.koc(koc, 99).series()).hasSize(24);
    }

    // ------------------------------------------------------------------ fakes

    private static final class FakeCampaigns implements CampaignStatsPort {
        BusinessData business = new BusinessData(List.of(), List.of());
        KocData koc = new KocData(List.of(), List.of());
        boolean fail;
        final List<String> tokens = new ArrayList<>();

        @Override
        public BusinessData business(String bearerToken) {
            tokens.add(bearerToken);
            if (fail) throw new SourceUnavailableException("campaign", "down", null);
            return business;
        }

        @Override
        public KocData koc(String bearerToken) {
            tokens.add(bearerToken);
            if (fail) throw new SourceUnavailableException("campaign", "down", null);
            return koc;
        }
    }

    private static final class FakePayouts implements PayoutStatsPort {
        List<Payout> bySource = List.of();
        /** Có thì trả theo sourceType (CAMPAIGN_INVITATION...), không thì luôn trả bySource. */
        Map<String, List<Payout>> byType;
        List<Payout> byKoc = List.of();
        boolean fail;
        String askedSourceType;
        Collection<String> askedIds;
        UUID askedKoc;

        @Override
        public List<Payout> succeededBySource(String sourceType, Collection<String> sourceIds) {
            askedSourceType = sourceType;
            askedIds = List.copyOf(sourceIds);
            if (fail) throw new SourceUnavailableException("payment", "down", null);
            return byType != null ? byType.getOrDefault(sourceType, List.of()) : bySource;
        }

        @Override
        public List<Payout> byKoc(UUID kocId) {
            askedKoc = kocId;
            if (fail) throw new SourceUnavailableException("payment", "down", null);
            return byKoc;
        }
    }
}
