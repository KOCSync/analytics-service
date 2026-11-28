package com.influencer.analytics.core.domain;

import java.util.UUID;

/**
 * Người xem dashboard — lấy từ JWT identity-service đã verify.
 *
 * @param role              claim role, chữ thường (business / koc / admin …)
 * @param businessProfileId claim business_profile_id, null nếu không phải business
 * @param kocProfileId      claim koc_profile_id, null nếu không phải koc
 * @param bearerToken       access token gốc — chuyển tiếp cho campaign-service (mỗi người chỉ thấy số của mình)
 */
public record Viewer(UUID userId, String role, UUID businessProfileId, UUID kocProfileId, String bearerToken) {

    public boolean isBusiness() {
        return "business".equals(role) && businessProfileId != null;
    }

    public boolean isKoc() {
        return "koc".equals(role) && kocProfileId != null;
    }
}
