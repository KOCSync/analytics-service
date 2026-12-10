package com.influencer.analytics.api.web;

import com.influencer.analytics.core.application.service.BusinessEfficiencyService;
import com.influencer.analytics.core.application.service.BusinessEfficiencyService.CostBasis;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/business/me/efficiency")
public class BusinessEfficiencyController {
    private final BusinessEfficiencyService service;

    public BusinessEfficiencyController(BusinessEfficiencyService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasRole('BUSINESS')")
    public List<BusinessEfficiencyService.Row> compare(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) List<UUID> campaignIds,
            @RequestParam(defaultValue = "ACTUAL") CostBasis costBasis) {
        return service.compare(OverviewController.viewer(jwt), campaignIds, costBasis);
    }
}
