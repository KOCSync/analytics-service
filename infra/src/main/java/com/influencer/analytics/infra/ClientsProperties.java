package com.influencer.analytics.infra;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code app.sources.*}: service nguồn.
 *
 * @param campaignBaseUrl       campaign-service, gồm context path (vd http://…/campaign) — gọi bằng JWT người xem
 * @param paymentBaseUrl        payment-service, gồm context path (vd http://…/payment)
 * @param paymentInternalSecret PAYMENT_INTERNAL_SECRET (header X-Internal-Secret). Trống → số tiền báo unavailable
 * @param timeout               timeout mỗi lần gọi (mặc định 3 giây)
 */
@ConfigurationProperties(prefix = "app.sources")
public record ClientsProperties(String campaignBaseUrl, String paymentBaseUrl, String paymentInternalSecret,
                                Duration timeout) {

    public Duration timeoutOrDefault() {
        return timeout == null ? Duration.ofSeconds(3) : timeout;
    }
}
