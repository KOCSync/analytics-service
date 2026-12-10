package com.influencer.analytics.infra;

import com.influencer.analytics.core.application.port.out.CampaignStatsPort;
import com.influencer.analytics.core.application.port.out.PayoutStatsPort;
import com.influencer.analytics.core.domain.OperationNotPermittedException;
import com.influencer.analytics.core.domain.SourceUnavailableException;
import com.influencer.analytics.infra.campaign.CampaignStatsAdapter;
import com.influencer.analytics.infra.payment.PayoutStatsAdapter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** JSON đúng như campaign-service StatsController / payment-service InternalStatsController trả về. */
class SourceAdaptersTest {

    private static final String SECRET = "payment-internal-secret-for-test";
    private static final UUID C1 = UUID.fromString("0d7a411c-3ee1-45b2-bd1a-e61e3498768a");
    private static final UUID T1 = UUID.fromString("3a7842d2-b349-4ad6-9aa2-75e28e1cde6b");
    private static final UUID KOC = UUID.fromString("d6b90c02-0c78-47d0-b8fd-a7db0320c732");

    private HttpServer server;
    private String base;
    private final List<String> authHeaders = new CopyOnWriteArrayList<>();
    private final List<String> secrets = new CopyOnWriteArrayList<>();
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private volatile int campaignStatus = 200;
    private volatile int simulationStatus = 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/campaign/api/v1/stats/business/me", ex -> {
            authHeaders.add(ex.getRequestHeaders().getFirst("Authorization"));
            reply(ex, campaignStatus, """
                    {"campaigns":[{"id":"%s","name":"Trắng Da","status":"ACTIVE","budget":10000000.00,
                      "createdAt":"2026-10-05T02:00:00Z","startDate":"2026-10-10","endDate":null}],
                     "tasks":[{"taskId":"%s","campaignId":"%s","kocId":"%s"}]}
                    """.formatted(C1, T1, C1, KOC));
        });
        server.createContext("/campaign/api/v1/stats/koc/me", ex -> reply(ex, 200, """
                {"joined":[{"campaignId":"%s","name":"Trắng Da","status":"COMPLETED","endDate":"2026-11-01",
                  "joinedAt":"2026-10-01T02:00:00Z"}],
                 "latestScores":[{"campaignId":"%s","score":78.50,"computedAt":"2026-10-02T02:00:00Z"}]}
                """.formatted(C1, C1)));
        server.createContext("/payment/api/v1/internal/stats/payouts/by-source", ex -> {
            secrets.add(ex.getRequestHeaders().getFirst("X-Internal-Secret"));
            bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            reply(ex, 200, """
                    [{"id":"%s","sourceType":"CAMPAIGN_TASK","sourceId":"%s","recipientKocId":"%s","amount":1500000,
                      "platformFee":150000,"status":"SUCCEEDED","createdAt":"2026-10-20T02:00:00Z","completedAt":"2026-10-20T03:00:00Z"}]
                    """.formatted(UUID.randomUUID(), T1, KOC));
        });
        server.createContext("/payment/api/v1/internal/view-compensation/stats/by-task", ex -> {
            secrets.add(ex.getRequestHeaders().getFirst("X-Internal-Secret"));
            bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            reply(ex, simulationStatus, """
                    [{"taskId":"%s","gross":800,"views":2000,"measuredAt":"2026-10-20T03:00:00Z"}]
                    """.formatted(T1));
        });
        server.createContext("/payment/api/v1/internal/stats/payouts/koc/" + KOC, ex -> {
            secrets.add(ex.getRequestHeaders().getFirst("X-Internal-Secret"));
            reply(ex, 200, "[]");
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static void reply(com.sun.net.httpserver.HttpExchange ex, int status, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    private ClientsProperties props() {
        return new ClientsProperties(base + "/campaign", base + "/payment", SECRET, Duration.ofSeconds(2));
    }

    @Test
    void campaignForwardsJwtAndParses() {
        CampaignStatsAdapter adapter = new CampaignStatsAdapter(props());

        CampaignStatsPort.BusinessData b = adapter.business("jwt-abc");
        assertThat(authHeaders).containsExactly("Bearer jwt-abc");
        assertThat(b.campaigns()).singleElement().satisfies(c -> {
            assertThat(c.status()).isEqualTo("ACTIVE");
            assertThat(c.budget()).isEqualByComparingTo("10000000");
            assertThat(c.startDate()).isEqualTo(LocalDate.of(2026, 10, 10));
        });
        assertThat(b.tasks()).singleElement().satisfies(t -> assertThat(t.taskId()).isEqualTo(T1));

        CampaignStatsPort.KocData k = adapter.koc("jwt-abc");
        assertThat(k.joined()).singleElement().satisfies(j -> assertThat(j.endDate()).isEqualTo(LocalDate.of(2026, 11, 1)));
        assertThat(k.latestScores()).singleElement().satisfies(s -> assertThat(s.score()).isEqualByComparingTo("78.5"));
    }

    @Test
    void campaign403IsForbiddenOtherErrorsUnavailable() {
        CampaignStatsAdapter adapter = new CampaignStatsAdapter(props());
        campaignStatus = 403;
        assertThatThrownBy(() -> adapter.business("t")).isInstanceOf(OperationNotPermittedException.class);
        campaignStatus = 500;
        assertThatThrownBy(() -> adapter.business("t")).isInstanceOf(SourceUnavailableException.class);

        CampaignStatsAdapter down = new CampaignStatsAdapter(
                new ClientsProperties("http://127.0.0.1:1/campaign", null, null, Duration.ofMillis(500)));
        assertThatThrownBy(() -> down.business("t")).isInstanceOf(SourceUnavailableException.class)
                .satisfies(e -> assertThat(((SourceUnavailableException) e).source()).isEqualTo("campaign"));
    }

    @Test
    void paymentSendsSecretParsesAndBatches() {
        PayoutStatsAdapter adapter = new PayoutStatsAdapter(props());

        List<PayoutStatsPort.Payout> paid = adapter.succeededBySource("CAMPAIGN_TASK", List.of(T1.toString()));
        assertThat(paid).singleElement().satisfies(p -> {
            assertThat(p.sourceId()).isEqualTo(T1.toString());
            assertThat(p.amount()).isEqualTo(1_500_000);
            assertThat(p.platformFee()).isEqualTo(150_000);
            assertThat(p.completedAt()).isNotNull();
        });
        assertThat(secrets).containsExactly(SECRET);
        assertThat(bodies.get(0)).contains("\"sourceType\":\"CAMPAIGN_TASK\"").contains(T1.toString());

        bodies.clear();
        adapter.succeededBySource("CAMPAIGN_TASK", IntStream.range(0, 5001).mapToObj(String::valueOf).toList());
        assertThat(bodies).hasSize(2);

        assertThat(adapter.byKoc(KOC)).isEmpty();
    }

    @Test
    void paymentWithoutSecretIsUnavailable() {
        PayoutStatsAdapter adapter = new PayoutStatsAdapter(
                new ClientsProperties(base + "/campaign", base + "/payment", "", Duration.ofSeconds(1)));
        assertThatThrownBy(() -> adapter.byKoc(KOC)).isInstanceOf(SourceUnavailableException.class);
        assertThat(secrets).isEmpty();
    }

    @Test
    void simulationUsesInternalStatsContractAndReportsUnavailableRoute() {
        PayoutStatsAdapter adapter = new PayoutStatsAdapter(props());

        assertThat(adapter.settledByTasks(List.of(T1))).singleElement().satisfies(row -> {
            assertThat(row.taskId()).isEqualTo(T1);
            assertThat(row.gross()).isEqualByComparingTo("800");
            assertThat(row.views()).isEqualTo(2000);
            assertThat(row.measuredAt()).isEqualTo(Instant.parse("2026-10-20T03:00:00Z"));
        });
        assertThat(secrets).containsExactly(SECRET);
        assertThat(bodies).containsExactly("{\"taskIds\":[\"" + T1 + "\"]}");

        simulationStatus = 404;
        assertThatThrownBy(() -> adapter.settledByTasks(List.of(T1))).isInstanceOf(SourceUnavailableException.class);
    }
}
