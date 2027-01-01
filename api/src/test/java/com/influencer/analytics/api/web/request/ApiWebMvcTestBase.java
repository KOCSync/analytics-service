package com.influencer.analytics.api.web.request;

import com.influencer.analytics.api.security.SecurityConfig;
import com.influencer.analytics.api.web.BusinessEfficiencyController;
import com.influencer.analytics.api.web.GlobalExceptionHandler;
import com.influencer.analytics.api.web.OverviewController;
import com.influencer.analytics.core.application.port.in.OverviewUseCase;
import com.influencer.analytics.core.application.service.BusinessEfficiencyService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Locale;
import java.util.UUID;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Nền chung cho test dữ liệu request đầu vào: 1 context @WebMvcTest cho mọi controller
 * (SecurityConfig thật + GlobalExceptionHandler thật + @PreAuthorize thật), use case là mock.
 * Không gọi campaign/payment/content-service thật.
 */
@WebMvcTest
@Import(ApiWebMvcTestBase.Wiring.class)
@TestPropertySource(properties = {
        "app.security.jwk-set-uri=http://127.0.0.1:1/never-called/jwks.json",
        "app.security.allowed-origins=http://localhost:5173"
})
public abstract class ApiWebMvcTestBase {

    static final String TOKEN = "fixture-bearer-token";

    @TestConfiguration
    @Import({SecurityConfig.class, GlobalExceptionHandler.class,
            OverviewController.class, BusinessEfficiencyController.class})
    static class Wiring {
    }

    @Autowired protected MockMvc mvc;

    @MockitoBean protected OverviewUseCase overview;
    @MockitoBean protected BusinessEfficiencyService efficiency;

    // --- JWT giả (không decode, không gọi JWKS) ---

    /** JWT có claim role + profile id tương ứng (business_profile_id / koc_profile_id). */
    protected static RequestPostProcessor as(String role, UUID userId, String profileClaim, String profileId) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> {
                    j.tokenValue(TOKEN).subject(userId.toString()).claim("role", role);
                    if (profileClaim != null && profileId != null) {
                        j.claim(profileClaim, profileId);
                    }
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT)));
    }

    protected static RequestPostProcessor business(UUID userId, UUID profileId) {
        return as("business", userId, "business_profile_id", profileId.toString());
    }

    protected static RequestPostProcessor business() {
        return business(UUID.randomUUID(), UUID.randomUUID());
    }

    protected static RequestPostProcessor koc(UUID userId, UUID profileId) {
        return as("koc", userId, "koc_profile_id", profileId.toString());
    }

    protected static RequestPostProcessor koc() {
        return koc(UUID.randomUUID(), UUID.randomUUID());
    }

    protected static RequestPostProcessor admin() {
        return as("admin", UUID.randomUUID(), null, null);
    }

    protected static RequestPostProcessor moderator() {
        return as("moderator", UUID.randomUUID(), null, null);
    }

    /** Body lỗi ProblemDetail của GlobalExceptionHandler. */
    protected static ResultMatcher[] problem(int httpStatus) {
        return new ResultMatcher[]{status().is(httpStatus), jsonPath("$.status").value(httpStatus)};
    }

    protected static ResultMatcher[] badParam(String name) {
        return new ResultMatcher[]{status().isBadRequest(), jsonPath("$.status").value(400),
                jsonPath("$.detail").value("Tham số không hợp lệ: " + name)};
    }

    protected static ResultMatcher[] forbidden() {
        return problem(403);
    }
}
