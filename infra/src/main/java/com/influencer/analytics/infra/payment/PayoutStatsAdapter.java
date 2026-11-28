package com.influencer.analytics.infra.payment;

import com.influencer.analytics.core.application.port.out.PayoutStatsPort;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import com.influencer.analytics.infra.ClientsProperties;
import com.influencer.analytics.infra.HttpCalls;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** payment-service /api/v1/internal/stats/payouts/** (X-Internal-Secret = PAYMENT_INTERNAL_SECRET). */
@Component
public class PayoutStatsAdapter implements PayoutStatsPort {

    static final String SOURCE = "payment";
    /** payment-service nhận tối đa 5000 sourceId mỗi lần. */
    static final int BATCH = 5000;
    private static final ParameterizedTypeReference<List<Payout>> LIST = new ParameterizedTypeReference<>() {
    };

    private final RestClient client;
    private final String secret;
    private final boolean configured;

    public PayoutStatsAdapter(ClientsProperties props) {
        this.secret = props.paymentInternalSecret();
        this.configured = props.paymentBaseUrl() != null && !props.paymentBaseUrl().isBlank()
                && secret != null && !secret.isBlank();
        this.client = HttpCalls.client(props.paymentBaseUrl(), props.timeoutOrDefault());
    }

    @Override
    public List<Payout> succeededBySource(String sourceType, Collection<String> sourceIds) {
        requireConfigured();
        List<String> ids = List.copyOf(sourceIds);
        List<Payout> out = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += BATCH) {
            List<String> batch = ids.subList(i, Math.min(ids.size(), i + BATCH));
            List<Payout> part = HttpCalls.call(SOURCE, () -> client.post()
                    .uri("/api/v1/internal/stats/payouts/by-source")
                    .header("X-Internal-Secret", secret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("sourceType", sourceType, "sourceIds", batch))
                    .retrieve().body(LIST), null);
            if (part != null) {
                out.addAll(part);
            }
        }
        return out;
    }

    @Override
    public List<Payout> byKoc(UUID kocId) {
        requireConfigured();
        List<Payout> r = HttpCalls.call(SOURCE, () -> client.get()
                .uri("/api/v1/internal/stats/payouts/koc/{kocId}", kocId)
                .header("X-Internal-Secret", secret)
                .retrieve().body(LIST), null);
        return r == null ? List.of() : r;
    }

    private void requireConfigured() {
        if (!configured) {
            throw new SourceUnavailableException(SOURCE,
                    "payment-service chưa cấu hình (PAYMENT_BASE_URL / PAYMENT_INTERNAL_SECRET)", null);
        }
    }
}
