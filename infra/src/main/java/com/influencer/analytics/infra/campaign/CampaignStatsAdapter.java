package com.influencer.analytics.infra.campaign;

import com.influencer.analytics.core.application.port.out.CampaignStatsPort;
import com.influencer.analytics.core.domain.OperationNotPermittedException;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import com.influencer.analytics.infra.ClientsProperties;
import com.influencer.analytics.infra.HttpCalls;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

/** campaign-service /api/v1/stats/** — chuyển tiếp JWT người xem nên campaign tự lọc theo business / KOC. */
@Component
public class CampaignStatsAdapter implements CampaignStatsPort {

    static final String SOURCE = "campaign";

    private final RestClient client;
    private final boolean configured;

    public CampaignStatsAdapter(ClientsProperties props) {
        this.configured = props.campaignBaseUrl() != null && !props.campaignBaseUrl().isBlank();
        this.client = HttpCalls.client(props.campaignBaseUrl(), props.timeoutOrDefault());
    }

    @Override
    public BusinessData business(String bearerToken) {
        BusinessData d = get("/api/v1/stats/business/me", bearerToken, BusinessData.class);
        return new BusinessData(nonNull(d.campaigns()), nonNull(d.tasks()), nonNull(d.invitations()));
    }

    @Override
    public KocData koc(String bearerToken) {
        KocData d = get("/api/v1/stats/koc/me", bearerToken, KocData.class);
        return new KocData(nonNull(d.joined()), nonNull(d.latestScores()));
    }

    private <T> T get(String path, String bearerToken, Class<T> type) {
        if (!configured) {
            throw new SourceUnavailableException(SOURCE, "campaign-service chưa cấu hình", null);
        }
        T body = HttpCalls.call(SOURCE, () -> client.get().uri(path)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                        .retrieve().body(type),
                status -> status == 403 ? new OperationNotPermittedException("campaign-service từ chối (403)") : null);
        if (body == null) {
            throw new SourceUnavailableException(SOURCE, "phản hồi rỗng", null);
        }
        return body;
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }
}
