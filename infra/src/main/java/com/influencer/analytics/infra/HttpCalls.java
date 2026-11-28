package com.influencer.analytics.infra;

import com.influencer.analytics.core.domain.SourceUnavailableException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/** RestClient có timeout + quy đổi lỗi HTTP sang SourceUnavailableException. */
public final class HttpCalls {

    private HttpCalls() {
    }

    public static RestClient client(String baseUrl, Duration timeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        RestClient.Builder b = RestClient.builder().requestFactory(factory);
        if (baseUrl != null && !baseUrl.isBlank()) {
            b.baseUrl(baseUrl);
        }
        return b.build();
    }

    /**
     * @param special lỗi riêng theo HTTP status (vd 403 → OperationNotPermittedException); trả null = mặc định
     */
    public static <T> T call(String source, Supplier<T> request, IntFunction<RuntimeException> special) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            RuntimeException mapped = special == null ? null : special.apply(status);
            if (mapped != null) {
                throw mapped;
            }
            throw new SourceUnavailableException(source, "HTTP " + status, e);
        } catch (RestClientException e) {
            throw new SourceUnavailableException(source, e.getClass().getSimpleName() + ": " + e.getMessage(), e);
        }
    }
}
