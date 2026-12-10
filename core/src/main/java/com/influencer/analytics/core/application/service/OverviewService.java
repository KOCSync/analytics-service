package com.influencer.analytics.core.application.service;

import com.influencer.analytics.core.application.port.in.OverviewUseCase;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort.BusinessData;
import com.influencer.analytics.core.application.port.out.CampaignStatsPort.KocData;
import com.influencer.analytics.core.application.port.out.PayoutStatsPort;
import com.influencer.analytics.core.application.port.out.PayoutStatsPort.Payout;
import com.influencer.analytics.core.domain.OperationNotPermittedException;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import com.influencer.analytics.core.domain.Viewer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Gom số liệu dashboard từ campaign-service (JWT người xem) và payment-service (secret nội bộ). Chỉ đọc.
 * Chỉ cache kết quả đầy đủ của trang KOC. Thống kê Business đọc lệnh chi mới trên mỗi yêu cầu.
 */
public class OverviewService implements OverviewUseCase {

    public static final String SOURCE_CAMPAIGN = "campaign";
    public static final String SOURCE_PAYMENT = "payment";

    static final Set<String> OPENED = Set.of("READY_TO_RECRUIT", "ACTIVE", "COMPLETED");
    static final String CANCELLED = "CANCELLED";
    static final String COMPLETED = "COMPLETED";
    static final int SCORE_WINDOW_MONTHS = 6;

    private static final System.Logger log = System.getLogger(OverviewService.class.getName());

    private final CampaignStatsPort campaigns;
    private final PayoutStatsPort payouts;
    private final Clock clock;
    private final ZoneId zone;
    /** payment-service: lệnh chi business trả KOC theo lời mời (sourceId = invitationId). */
    static final String INVITATION_SOURCE_TYPE = "CAMPAIGN_INVITATION";
    private static final UUID NIL = new UUID(0, 0);

    private final String taskSourceType;
    private final TtlCache<String, KocOverview> kocCache;

    public OverviewService(CampaignStatsPort campaigns, PayoutStatsPort payouts, Clock clock, ZoneId zone,
                           String taskSourceType, Duration cacheTtl) {
        this.campaigns = Objects.requireNonNull(campaigns);
        this.payouts = Objects.requireNonNull(payouts);
        this.clock = Objects.requireNonNull(clock);
        this.zone = Objects.requireNonNull(zone);
        this.taskSourceType = Objects.requireNonNull(taskSourceType);
        this.kocCache = new TtlCache<>(cacheTtl, clock, 5_000);
    }

    // ------------------------------------------------------------------ business

    @Override
    public BusinessOverview business(Viewer viewer, int months) {
        if (viewer == null || !viewer.isBusiness()) {
            throw new OperationNotPermittedException("Chỉ tài khoản doanh nghiệp đã có hồ sơ xem được số liệu này");
        }
        return computeBusiness(viewer, range(months));
    }

    private BusinessOverview computeBusiness(Viewer viewer, List<YearMonth> range) {
        List<String> unavailable = new ArrayList<>();
        BusinessData data = null;
        try {
            data = campaigns.business(viewer.bearerToken());
        } catch (SourceUnavailableException e) {
            unavailable(unavailable, e);
        }

        Map<UUID, Long> spentByCampaign = null;
        Map<UUID, Long> costByCampaign = null;
        Map<YearMonth, Long> spentByMonth = null;
        Long adSpend = null;
        List<BusinessPayout> history = new ArrayList<>();
        if (data != null) {
            Map<UUID, String> campaignNames = new HashMap<>();
            data.campaigns().forEach(c -> campaignNames.put(c.id(), c.name()));
            Map<String, UUID> campaignOfTask = new HashMap<>();
            data.tasks().forEach(t -> campaignOfTask.put(t.taskId().toString(), t.campaignId()));
            Map<String, UUID> campaignOfInvitation = new HashMap<>();
            data.invitations().forEach(i -> campaignOfInvitation.put(i.invitationId().toString(), i.campaignId()));
            try {
                // Thực chi = lệnh chi SUCCEEDED theo task (cũ) + theo lời mời (business bấm trả KOC).
                List<Map.Entry<Payout, UUID>> paid = new ArrayList<>();
                if (!campaignOfTask.isEmpty()) {
                    payouts.succeededBySource(taskSourceType, campaignOfTask.keySet())
                            .forEach(p -> paid.add(Map.entry(p, orNil(campaignOfTask.get(p.sourceId())))));
                }
                if (!campaignOfInvitation.isEmpty()) {
                    payouts.succeededBySource(INVITATION_SOURCE_TYPE, campaignOfInvitation.keySet())
                            .forEach(p -> paid.add(Map.entry(p, orNil(campaignOfInvitation.get(p.sourceId())))));
                }
                spentByCampaign = new HashMap<>();
                costByCampaign = new HashMap<>();
                spentByMonth = new HashMap<>();
                long total = 0;
                for (Map.Entry<Payout, UUID> entry : paid) {
                    Payout p = entry.getKey();
                    UUID campaignId = NIL.equals(entry.getValue()) ? null : entry.getValue();
                    if (campaignId == null) {
                        continue;
                    }
                    total += p.amount();
                    spentByCampaign.merge(campaignId, p.amount(), Long::sum);
                    costByCampaign.merge(campaignId, p.amount() + p.platformFee(), Long::sum);
                    Instant at = p.completedAt() != null ? p.completedAt() : p.createdAt();
                    if (at != null) {
                        YearMonth month = YearMonth.from(at.atZone(zone));
                        spentByMonth.merge(month, p.amount(), Long::sum);
                        if (range.contains(month)) {
                            history.add(new BusinessPayout(p.id(), campaignId, campaignNames.get(campaignId),
                                    p.amount(), at));
                        }
                    }
                }
                adSpend = total;
            } catch (SourceUnavailableException e) {
                unavailable(unavailable, e);
            }
        }

        Integer opened = null;
        Map<String, Integer> byStatus = new LinkedHashMap<>();
        Map<YearMonth, Integer> openedByMonth = new HashMap<>();
        List<CampaignSpend> spend = new ArrayList<>();
        if (data != null) {
            for (String s : List.of("READY_TO_RECRUIT", "ACTIVE", "COMPLETED")) {
                byStatus.put(s, 0);
            }
            int count = 0;
            for (CampaignStatsPort.Campaign c : data.campaigns()) {
                if (!OPENED.contains(c.status())) {
                    continue;
                }
                count++;
                byStatus.merge(c.status(), 1, Integer::sum);
                if (c.createdAt() != null) {
                    openedByMonth.merge(YearMonth.from(c.createdAt().atZone(zone)), 1, Integer::sum);
                }
                spend.add(new CampaignSpend(c.id(), c.name(), c.status(), c.budget(),
                        spentByCampaign == null ? null : spentByCampaign.getOrDefault(c.id(), 0L),
                        costByCampaign == null ? null : costByCampaign.getOrDefault(c.id(), 0L)));
            }
            opened = count;
        }

        List<BusinessMonth> series = new ArrayList<>();
        for (YearMonth m : range) {
            series.add(new BusinessMonth(m.toString(),
                    spentByMonth == null ? null : spentByMonth.getOrDefault(m, 0L),
                    data == null ? null : openedByMonth.getOrDefault(m, 0), 0, 0));
        }
        return new BusinessOverview(range.get(0).atDay(1), today(),
                new BusinessTotals(adSpend, opened, 0, 0), data == null ? Map.of() : byStatus, spend, series,
                false, List.copyOf(unavailable), history.stream()
                        .sorted(java.util.Comparator.comparing(BusinessPayout::paidAt).reversed()
                                .thenComparing(BusinessPayout::payoutId))
                        .toList());
    }

    // ------------------------------------------------------------------ koc

    @Override
    public KocOverview koc(Viewer viewer, int months) {
        if (viewer == null || !viewer.isKoc()) {
            throw new OperationNotPermittedException("Chỉ tài khoản KOC đã có hồ sơ xem được số liệu này");
        }
        List<YearMonth> range = range(months);
        String key = viewer.kocProfileId() + ":" + range.size();
        return kocCache.get(key).orElseGet(() -> {
            KocOverview o = computeKoc(viewer, range);
            if (o.unavailable().isEmpty()) {
                kocCache.put(key, o);
            }
            return o;
        });
    }

    private KocOverview computeKoc(Viewer viewer, List<YearMonth> range) {
        List<String> unavailable = new ArrayList<>();

        KocData data = null;
        try {
            data = campaigns.koc(viewer.bearerToken());
        } catch (SourceUnavailableException e) {
            unavailable(unavailable, e);
        }
        List<Payout> own = null;
        try {
            own = payouts.byKoc(viewer.kocProfileId());
        } catch (SourceUnavailableException e) {
            unavailable(unavailable, e);
        }

        Integer joinedCount = null;
        Map<YearMonth, Integer> joinedByMonth = new HashMap<>();
        BigDecimal avgScore = null;
        Integer scored = null;
        List<ScorePoint> points = new ArrayList<>();
        if (data != null) {
            Map<UUID, CampaignStatsPort.Joined> joined = new LinkedHashMap<>();
            for (CampaignStatsPort.Joined j : data.joined()) {
                if (CANCELLED.equals(j.status()) || joined.containsKey(j.campaignId())) {
                    continue;
                }
                joined.put(j.campaignId(), j);
                if (j.joinedAt() != null) {
                    joinedByMonth.merge(YearMonth.from(j.joinedAt().atZone(zone)), 1, Integer::sum);
                }
            }
            joinedCount = joined.size();

            LocalDate today = today();
            LocalDate windowStart = today.minusMonths(SCORE_WINDOW_MONTHS);
            BigDecimal sum = BigDecimal.ZERO;
            int n = 0;
            Set<UUID> seen = new HashSet<>();
            for (CampaignStatsPort.LatestScore s : data.latestScores()) {
                CampaignStatsPort.Joined j = joined.get(s.campaignId());
                if (j == null || s.score() == null || !seen.add(s.campaignId()) || !COMPLETED.equals(j.status())
                        || j.endDate() == null || j.endDate().isBefore(windowStart) || j.endDate().isAfter(today)) {
                    continue;
                }
                sum = sum.add(s.score());
                n++;
                points.add(new ScorePoint(j.campaignId(), j.name(), j.endDate(), s.score()));
            }
            points.sort(java.util.Comparator.comparing(ScorePoint::endDate));
            scored = n;
            avgScore = n == 0 ? null : sum.divide(BigDecimal.valueOf(n), 1, RoundingMode.HALF_UP);
        }

        Long earned = null;
        Long pending = null;
        Map<YearMonth, Long> earnedByMonth = new HashMap<>();
        if (own != null) {
            long e = 0;
            long p = 0;
            for (Payout x : own) {
                switch (x.status()) {
                    case "SUCCEEDED" -> {
                        e += x.amount();
                        Instant at = x.completedAt() != null ? x.completedAt() : x.createdAt();
                        if (at != null) {
                            earnedByMonth.merge(YearMonth.from(at.atZone(zone)), x.amount(), Long::sum);
                        }
                    }
                    case "PENDING", "PROCESSING" -> p += x.amount();
                    default -> { }
                }
            }
            earned = e;
            pending = p;
        }

        List<KocMonth> series = new ArrayList<>();
        for (YearMonth m : range) {
            series.add(new KocMonth(m.toString(), own == null ? null : earnedByMonth.getOrDefault(m, 0L),
                    data == null ? null : joinedByMonth.getOrDefault(m, 0)));
        }
        return new KocOverview(range.get(0).atDay(1), today(),
                new KocTotals(joinedCount, earned, pending, avgScore, scored), series, points,
                List.copyOf(unavailable));
    }

    // ------------------------------------------------------------------ chung

    private List<YearMonth> range(int months) {
        int n = Math.max(1, Math.min(months, MAX_MONTHS));
        YearMonth current = YearMonth.from(today());
        List<YearMonth> out = new ArrayList<>(n);
        for (int i = n - 1; i >= 0; i--) {
            out.add(current.minusMonths(i));
        }
        return out;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    /** Map.entry không nhận null — lệnh chi không khớp campaign nào được bỏ qua ở vòng cộng. */
    private static UUID orNil(UUID id) {
        return id == null ? NIL : id;
    }

    private static void unavailable(List<String> out, SourceUnavailableException e) {
        log.log(System.Logger.Level.WARNING, "Nguồn " + e.source() + " lỗi: " + e.getMessage());
        if (!out.contains(e.source())) {
            out.add(e.source());
        }
    }
}
