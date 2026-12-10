package com.influencer.analytics.config;

import com.influencer.analytics.core.application.port.out.CampaignStatsPort;
import com.influencer.analytics.core.application.port.out.ContentMetricsPort;
import com.influencer.analytics.core.application.port.out.PayoutStatsPort;
import com.influencer.analytics.core.application.port.out.ViewCompensationStatsPort;
import com.influencer.analytics.core.application.service.OverviewService;
import com.influencer.analytics.core.application.service.BusinessEfficiencyService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

/** Wiring application layer — service trong core không phụ thuộc Spring nên khai bean ở đây. */
@Configuration
public class UseCaseConfig {

    @Bean
    BusinessEfficiencyService businessEfficiencyService(OverviewService overview, ContentMetricsPort content,
                                                         CampaignStatsPort campaigns, ViewCompensationStatsPort simulation) {
        return new BusinessEfficiencyService(overview, content, campaigns, simulation);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    OverviewService overviewService(CampaignStatsPort campaigns, PayoutStatsPort payouts, Clock clock,
                                    @Value("${app.overview.zone:Asia/Ho_Chi_Minh}") String zone,
                                    @Value("${app.overview.task-source-type:CAMPAIGN_TASK}") String taskSourceType,
                                    @Value("${app.overview.cache-ttl:PT5M}") Duration cacheTtl) {
        return new OverviewService(campaigns, payouts, clock, ZoneId.of(zone), taskSourceType, cacheTtl);
    }
}
