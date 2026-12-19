package com.influencer.analytics.core.application.port.in;

import com.influencer.analytics.core.domain.Viewer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dashboard. Tiền VND (long). Tháng theo giờ Việt Nam, dạng "2026-11".
 * Số nào lấy không được thì null và tên nguồn nằm trong {@code unavailable}.
 */
public interface OverviewUseCase {

    int MAX_MONTHS = 24;

    // ------------------------------------------------------------------ business

    /**
     * @param adSpend          thực chi: tổng lệnh chi SUCCEEDED cho task của mọi campaign (mọi thời điểm)
     * @param campaignsOpened  campaign READY_TO_RECRUIT / ACTIVE / COMPLETED (không tính DRAFT, CANCELLED)
     * @param successfulOrders đơn qua mã KOC — chưa có luồng mã giảm giá, luôn 0
     */
    record BusinessTotals(Long adSpend, Integer campaignsOpened, long successfulOrders, long orderRevenue) {
    }

    /** Thực chi so với ngân sách (ngân sách là số dự kiến lúc tạo campaign). actualSpent null khi payment lỗi. */
    record CampaignSpend(UUID campaignId, String name, String status, BigDecimal budget, Long actualSpent,
                         Long payoutCost) {
    }

    record BusinessMonth(String month, Long adSpend, Integer campaignsOpened, long orders, long orderRevenue) {
    }

    record BusinessPayout(UUID payoutId, UUID campaignId, String campaignName, long amount, Instant paidAt) {
    }

    record BusinessOverview(LocalDate from, LocalDate to, BusinessTotals totals,
                            Map<String, Integer> campaignsByStatus, List<CampaignSpend> campaigns,
                            List<BusinessMonth> series, boolean ordersTracked, List<String> unavailable,
                            List<BusinessPayout> payouts) {
    }

    // ------------------------------------------------------------------ koc

    /**
     * @param campaignsJoined campaign đã join (có workspace), không tính campaign CANCELLED
     * @param earned          tổng lệnh chi SUCCEEDED (mọi thời điểm)
     * @param pendingPayout   lệnh chi PENDING / PROCESSING
     * @param avgScore        trung bình điểm mới nhất ở các campaign đã join, COMPLETED, end_date trong 6 tháng
     * @param scoredCampaigns số campaign tính vào avgScore
     */
    record KocTotals(Integer campaignsJoined, Long earned, Long pendingPayout, BigDecimal avgScore,
                     Integer scoredCampaigns) {
    }

    record KocMonth(String month, Long earned, Integer campaignsJoined) {
    }

    record ScorePoint(UUID campaignId, String name, LocalDate endDate, BigDecimal score) {
    }

    record KocOverview(LocalDate from, LocalDate to, KocTotals totals, List<KocMonth> series,
                       List<ScorePoint> scores, List<String> unavailable) {
    }

    /** months: số tháng gần nhất cho biểu đồ (gồm tháng hiện tại), 1..24. */
    BusinessOverview business(Viewer viewer, int months);

    KocOverview koc(Viewer viewer, int months);
}
