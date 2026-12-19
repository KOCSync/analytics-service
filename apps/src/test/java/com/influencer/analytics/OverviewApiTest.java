package com.influencer.analytics;

import com.influencer.analytics.core.application.port.out.CampaignStatsPort;
import com.influencer.analytics.core.application.port.out.PayoutStatsPort;
import com.influencer.analytics.core.application.port.out.ViewCompensationStatsPort.Settlement;
import com.influencer.analytics.infra.payment.PayoutStatsAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.security.jwk-set-uri=http://localhost:1/jwks.json")
@AutoConfigureMockMvc
class OverviewApiTest {

    private static final UUID BIZ = UUID.randomUUID();
    private static final UUID KOC = UUID.randomUUID();
    private static final UUID C1 = UUID.randomUUID();
    private static final UUID T1 = UUID.randomUUID();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    CampaignStatsPort campaigns;

    @MockitoBean
    PayoutStatsAdapter payouts;

    @Test
    void businessOverviewForwardsTokenAndReturnsTotals() throws Exception {
        when(campaigns.business("biz-token")).thenReturn(new CampaignStatsPort.BusinessData(
                List.of(new CampaignStatsPort.Campaign(C1, "Trắng Da", "ACTIVE", new BigDecimal("10000000"),
                        Instant.now(), null, null)),
                List.of(new CampaignStatsPort.Task(T1, C1, KOC))));
        when(payouts.succeededBySource(eq("CAMPAIGN_TASK"), anyCollection())).thenReturn(List.of(
                new PayoutStatsPort.Payout(UUID.randomUUID(), T1.toString(), KOC, 1_500_000, "SUCCEEDED",
                        Instant.now(), Instant.now())));

        mvc.perform(get("/api/v1/business/me/overview").param("months", "3")
                        .with(jwt().jwt(j -> j.tokenValue("biz-token").subject(UUID.randomUUID().toString())
                                        .claim("role", "business").claim("business_profile_id", BIZ.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_BUSINESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.adSpend").value(1_500_000))
                .andExpect(jsonPath("$.totals.campaignsOpened").value(1))
                .andExpect(jsonPath("$.totals.successfulOrders").value(0))
                .andExpect(jsonPath("$.campaigns[0].actualSpent").value(1_500_000))
                .andExpect(jsonPath("$.series.length()").value(3))
                .andExpect(jsonPath("$.unavailable.length()").value(0));
    }

    @Test
    void kocCannotReadBusinessOverviewAndAnonymousIs401() throws Exception {
        mvc.perform(get("/api/v1/business/me/overview")
                        .with(jwt().jwt(j -> j.claim("role", "koc").claim("koc_profile_id", KOC.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_KOC"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/koc/me/overview")).andExpect(status().isUnauthorized());
    }

    @Test
    void businessSelectsSimulationForOwnedCampaignTasks() throws Exception {
        when(campaigns.business("biz-token")).thenReturn(new CampaignStatsPort.BusinessData(
                List.of(new CampaignStatsPort.Campaign(C1, "Trắng Da", "ACTIVE", null, null, null, null)),
                List.of(new CampaignStatsPort.Task(T1, C1, KOC))));
        when(payouts.settledByTasks(anyCollection())).thenReturn(List.of(
                new Settlement(T1, new BigDecimal("800"), 2000L, Instant.now())));

        mvc.perform(get("/api/v1/business/me/efficiency")
                        .param("campaignIds", C1.toString()).param("costBasis", "SIMULATED")
                        .with(jwt().jwt(j -> j.tokenValue("biz-token").subject(UUID.randomUUID().toString())
                                        .claim("role", "business").claim("business_profile_id", BIZ.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_BUSINESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].cost").value(800))
                .andExpect(jsonPath("$[0].costPerThousandViews").value(400.0))
                .andExpect(jsonPath("$[0].settledTasksWithViews").value(1));
    }

    @Test
    void kocWithoutProfileClaimIs403() throws Exception {
        mvc.perform(get("/api/v1/koc/me/overview")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("role", "koc"))
                                .authorities(new SimpleGrantedAuthority("ROLE_KOC"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void kocOverview() throws Exception {
        when(campaigns.koc(any())).thenReturn(new CampaignStatsPort.KocData(List.of(), List.of()));
        when(payouts.byKoc(KOC)).thenReturn(List.of(new PayoutStatsPort.Payout(UUID.randomUUID(), "t", KOC,
                2_000_000, "SUCCEEDED", Instant.now(), Instant.now())));

        mvc.perform(get("/api/v1/koc/me/overview")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("role", "koc")
                                        .claim("koc_profile_id", KOC.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_KOC"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.earned").value(2_000_000))
                .andExpect(jsonPath("$.totals.campaignsJoined").value(0))
                .andExpect(jsonPath("$.totals.avgScore").doesNotExist());
    }
}
