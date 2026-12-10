package com.influencer.analytics.infra;

import com.influencer.analytics.core.application.port.out.ContentMetricsPort;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class ContentMetricsAdapter implements ContentMetricsPort {
    private final RestClient content;
    private final boolean configured;

    public ContentMetricsAdapter(@Value("${CONTENT_BASE_URL:}") String baseUrl) {
        configured = !baseUrl.isBlank();
        content = HttpCalls.client(baseUrl, Duration.ofSeconds(3));
    }

    @Override
    public List<Metric> campaign(UUID campaignId, String bearerToken) {
        if (!configured) throw new SourceUnavailableException("content", "Content Service is not configured", null);
        var metrics = HttpCalls.call("content", () -> content.get()
                .uri("/api/v1/published-posts/campaigns/{id}/published-posts-with-metrics", campaignId)
                .headers(h -> h.setBearerAuth(bearerToken))
                .retrieve().body(Metric[].class), null);
        if (metrics == null || Arrays.stream(metrics).anyMatch(m -> m == null || m.status() == null || m.id() == null)) {
            throw new SourceUnavailableException("content", "Post metrics are unavailable", null);
        }
        return Arrays.asList(metrics);
    }
}
