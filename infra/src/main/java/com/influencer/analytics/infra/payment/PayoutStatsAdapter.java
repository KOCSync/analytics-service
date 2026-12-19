package com.influencer.analytics.infra.payment;

import com.influencer.analytics.core.application.port.out.PayoutStatsPort;
import com.influencer.analytics.core.application.port.out.ViewCompensationStatsPort;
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
public class PayoutStatsAdapter implements PayoutStatsPort, ViewCompensationStatsPort {

    static final String SOURCE = "payment";
    /** payment-service nhận tối đa 5000 sourceId mỗi lần. */
    static final int BATCH = 5000;
    private static final int SIMULATION_BATCH = 1000;
    private static final ParameterizedTypeReference<List<Payout>> LIST = new ParameterizedTypeReference<>() {
    };
    private static final ParameterizedTypeReference<List<Settlement>> SIMULATION_LIST =
            new ParameterizedTypeReference<>() {};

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

    @Override
    public List<Settlement> settledByTasks(Collection<UUID> taskIds) {
        requireConfigured();
        List<UUID> ids = List.copyOf(taskIds);
        List<Settlement> settled = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += SIMULATION_BATCH) {
            List<UUID> batch = ids.subList(i, Math.min(ids.size(), i + SIMULATION_BATCH));
            List<Settlement> part = HttpCalls.call(SOURCE, () -> client.post()
                    .uri("/api/v1/internal/view-compensation/stats/by-task")
                    .header("X-Internal-Secret", secret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("taskIds", batch))
                    .retrieve().body(SIMULATION_LIST), null);
            if (part == null || part.stream().anyMatch(row -> row == null || row.taskId() == null
                    || row.gross() == null || row.gross().signum() < 0 || (row.views() != null && row.views() < 0))) {
                throw new SourceUnavailableException(SOURCE, "Simulation settlements are unavailable", null);
            }
            settled.addAll(part);
        }
        return settled;
    }

    private void requireConfigured() {
        if (!configured) {
            throw new SourceUnavailableException(SOURCE,
                    "payment-service chưa cấu hình (PAYMENT_BASE_URL / PAYMENT_INTERNAL_SECRET)", null);
        }
    }
}
