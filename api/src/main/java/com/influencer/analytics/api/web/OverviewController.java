package com.influencer.analytics.api.web;

import com.influencer.analytics.core.application.port.in.OverviewUseCase;
import com.influencer.analytics.core.application.port.in.OverviewUseCase.BusinessOverview;
import com.influencer.analytics.core.application.port.in.OverviewUseCase.KocOverview;
import com.influencer.analytics.core.domain.Viewer;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.UUID;

/** Dashboard của người đang đăng nhập. {@code months}: số tháng gần nhất cho biểu đồ (1..24, mặc định 6). */
@RestController
@RequestMapping("/api/v1")
public class OverviewController {

    private final OverviewUseCase overview;

    public OverviewController(OverviewUseCase overview) {
        this.overview = overview;
    }

    @GetMapping("/business/me/overview")
    @PreAuthorize("hasRole('BUSINESS')")
    public BusinessOverview business(@AuthenticationPrincipal Jwt jwt,
                                     @RequestParam(defaultValue = "6") int months) {
        return overview.business(viewer(jwt), months);
    }

    @GetMapping("/koc/me/overview")
    @PreAuthorize("hasRole('KOC')")
    public KocOverview koc(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "6") int months) {
        return overview.koc(viewer(jwt), months);
    }

    static Viewer viewer(Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        return new Viewer(UUID.fromString(jwt.getSubject()), role == null ? null : role.toLowerCase(Locale.ROOT),
                uuid(jwt, "business_profile_id"), uuid(jwt, "koc_profile_id"), jwt.getTokenValue());
    }

    private static UUID uuid(Jwt jwt, String claim) {
        String v = jwt.getClaimAsString(claim);
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(v);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
