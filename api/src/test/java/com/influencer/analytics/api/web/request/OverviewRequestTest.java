package com.influencer.analytics.api.web.request;

import com.influencer.analytics.core.application.port.in.OverviewUseCase.BusinessOverview;
import com.influencer.analytics.core.application.port.in.OverviewUseCase.BusinessTotals;
import com.influencer.analytics.core.application.port.in.OverviewUseCase.KocOverview;
import com.influencer.analytics.core.application.port.in.OverviewUseCase.KocTotals;
import com.influencer.analytics.core.domain.OperationNotPermittedException;
import com.influencer.analytics.core.domain.Viewer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/business/me/overview và GET /api/v1/koc/me/overview — tham số months + JWT. */
class OverviewRequestTest extends ApiWebMvcTestBase {

    private static final String BUSINESS_URL = "/api/v1/business/me/overview";
    private static final String KOC_URL = "/api/v1/koc/me/overview";

    private static final LocalDate FROM = LocalDate.parse("2026-08-01");
    private static final LocalDate TO = LocalDate.parse("2027-01-01");

    @BeforeEach
    void stubs() {
        when(overview.business(any(), anyInt())).thenReturn(new BusinessOverview(FROM, TO,
                new BusinessTotals(1_500_000L, 2, 0, 0), Map.of("ACTIVE", 2), List.of(), List.of(), false,
                List.of(), List.of()));
        when(overview.koc(any(), anyInt())).thenReturn(new KocOverview(FROM, TO,
                new KocTotals(1, 2_000_000L, 0L, null, 0), List.of(), List.of(), List.of()));
    }

    // ------------------------------------------------------------------ business

    @Nested
    class BusinessOverviewEndpoint {

        @Test
        void happy_mặcĐịnh6Tháng_chuyểnViewerTừJwt() throws Exception {
            UUID user = UUID.randomUUID();
            UUID profile = UUID.randomUUID();
            mvc.perform(get(BUSINESS_URL).with(business(user, profile)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.from").value("2026-08-01"))
                    .andExpect(jsonPath("$.to").value("2027-01-01"))
                    .andExpect(jsonPath("$.totals.adSpend").value(1_500_000))
                    .andExpect(jsonPath("$.totals.campaignsOpened").value(2))
                    .andExpect(jsonPath("$.campaignsByStatus.ACTIVE").value(2))
                    .andExpect(jsonPath("$.unavailable").isArray());

            ArgumentCaptor<Viewer> viewer = ArgumentCaptor.forClass(Viewer.class);
            verify(overview).business(viewer.capture(), eq(6));
            assertThat(viewer.getValue().userId()).isEqualTo(user);
            assertThat(viewer.getValue().role()).isEqualTo("business");
            assertThat(viewer.getValue().businessProfileId()).isEqualTo(profile);
            assertThat(viewer.getValue().kocProfileId()).isNull();
            assertThat(viewer.getValue().bearerToken()).isEqualTo(TOKEN);
        }

        @ParameterizedTest
        @ValueSource(strings = {"1", "2", "23", "24"})
        void happy_monthsTrongKhoảng(String months) throws Exception {
            mvc.perform(get(BUSINESS_URL).param("months", months).with(business()))
                    .andExpect(status().isOk());
            verify(overview).business(any(), eq(Integer.parseInt(months)));
        }

        /** Ngoài 1..24 controller không chặn: OverviewService tự kẹp về 1..24 (hành vi chủ đích, không báo lỗi). */
        @ParameterizedTest
        @ValueSource(strings = {"0", "-1", "25", "2147483647", "-2147483648"})
        void biên_monthsNgoàiKhoảng_chuyểnNguyênChoServiceKẹp(String months) throws Exception {
            mvc.perform(get(BUSINESS_URL).param("months", months).with(business()))
                    .andExpect(status().isOk());
            verify(overview).business(any(), eq(Integer.parseInt(months)));
        }

        @Test
        void thiếu_monthsRỗng_dùngMặcĐịnh6() throws Exception {
            mvc.perform(get(BUSINESS_URL).param("months", "").with(business()))
                    .andExpect(status().isOk());
            verify(overview).business(any(), eq(6));
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "1.5", "6a", "2147483648", "-2147483649", "99999999999999999999", "true"})
        void saiFormat_monthsKhôngPhảiInt_400(String months) throws Exception {
            mvc.perform(get(BUSINESS_URL).param("months", months).with(business()))
                    .andExpectAll(badParam("months"));
            verifyNoInteractions(overview);
        }

        @Test
        void quyền_khôngToken_401() throws Exception {
            mvc.perform(get(BUSINESS_URL)).andExpect(status().isUnauthorized());
            verifyNoInteractions(overview);
        }

        @Test
        void quyền_sai_role_403() throws Exception {
            mvc.perform(get(BUSINESS_URL).with(koc())).andExpectAll(forbidden());
            mvc.perform(get(BUSINESS_URL).with(admin())).andExpectAll(forbidden());
            mvc.perform(get(BUSINESS_URL).with(moderator())).andExpectAll(forbidden());
            verifyNoInteractions(overview);
        }

        @Test
        void quyền_jwtKhôngCóRole_403() throws Exception {
            mvc.perform(get(BUSINESS_URL).with(org.springframework.security.test.web.servlet.request
                            .SecurityMockMvcRequestPostProcessors.jwt()
                            .jwt(j -> j.subject(UUID.randomUUID().toString()))))
                    .andExpectAll(forbidden());
            verifyNoInteractions(overview);
        }

        /** Claim business_profile_id sai định dạng → viewer không có hồ sơ; use case từ chối → 403. */
        @ParameterizedTest
        @ValueSource(strings = {"not-a-uuid", "", "   ", "123"})
        void nghiệpVụ_profileClaimSai_viewerKhôngHồSơ_403(String claim) throws Exception {
            when(overview.business(any(), anyInt())).thenAnswer(inv -> {
                Viewer v = inv.getArgument(0);
                if (!v.isBusiness()) {
                    throw new OperationNotPermittedException("Chỉ tài khoản doanh nghiệp đã có hồ sơ xem được số liệu này");
                }
                return null;
            });
            mvc.perform(get(BUSINESS_URL).with(as("business", UUID.randomUUID(), "business_profile_id", claim)))
                    .andExpectAll(forbidden())
                    .andExpect(jsonPath("$.detail").value("Chỉ tài khoản doanh nghiệp đã có hồ sơ xem được số liệu này"));
        }

        @Test
        void nghiệpVụ_thiếuProfileClaim_403() throws Exception {
            when(overview.business(any(), anyInt()))
                    .thenThrow(new OperationNotPermittedException("Chỉ tài khoản doanh nghiệp đã có hồ sơ xem được số liệu này"));
            mvc.perform(get(BUSINESS_URL).with(as("business", UUID.randomUUID(), null, null)))
                    .andExpectAll(forbidden());
        }

        @Test
        void lỗiKhôngMongĐợi_500_khôngLộChiTiết() throws Exception {
            when(overview.business(any(), anyInt())).thenThrow(new IllegalStateException("db password=xyz"));
            mvc.perform(get(BUSINESS_URL).with(business()))
                    .andExpectAll(problem(500))
                    .andExpect(jsonPath("$.detail").value("Lỗi hệ thống"));
        }

        @Test
        @Disabled("BUG: GlobalExceptionHandler bắt Exception.class nên sai method (POST/DELETE) trả 500 thay vì 405")
        void saiMethod_405() throws Exception {
            mvc.perform(post(BUSINESS_URL).with(business()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isMethodNotAllowed());
            mvc.perform(delete(BUSINESS_URL).with(business())).andExpect(status().isMethodNotAllowed());
        }

        /** Ghi nhận hành vi hiện tại của BUG ở trên (để biết khi nào được sửa). */
        @Test
        void saiMethod_hiệnTrạngTrả500() throws Exception {
            mvc.perform(post(BUSINESS_URL).with(business())).andExpect(status().isInternalServerError());
        }

        /** Spring đọc số dạng hex/khoảng trắng hai đầu (NumberUtils): không phải lỗi, ghi nhận hành vi. */
        @ParameterizedTest
        @ValueSource(strings = {"0x10", " 12 ", "#10"})
        void format_monthsHexHoặcCóKhoảngTrắng_đượcChấpNhận(String months) throws Exception {
            mvc.perform(get(BUSINESS_URL).param("months", months).with(business())).andExpect(status().isOk());
        }

        @Test
        void đườngDẫnKhôngTồnTại_hiệnTrạngTrả500() throws Exception {
            mvc.perform(get(BUSINESS_URL + "x").with(business())).andExpect(status().isInternalServerError());
        }

        @Test
        @Disabled("BUG: đường dẫn không tồn tại (NoResourceFoundException) rơi vào handler Exception.class → 500 thay vì 404")
        void đườngDẫnKhôngTồnTại_404() throws Exception {
            mvc.perform(get(BUSINESS_URL + "x").with(business())).andExpect(status().isNotFound());
        }
    }

    // ------------------------------------------------------------------ koc

    @Nested
    class KocOverviewEndpoint {

        @Test
        void happy_mặcĐịnh6Tháng_chuyểnViewerTừJwt() throws Exception {
            UUID user = UUID.randomUUID();
            UUID profile = UUID.randomUUID();
            mvc.perform(get(KOC_URL).with(koc(user, profile)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totals.earned").value(2_000_000))
                    .andExpect(jsonPath("$.totals.campaignsJoined").value(1))
                    .andExpect(jsonPath("$.totals.avgScore").doesNotExist())
                    .andExpect(jsonPath("$.series").isArray())
                    .andExpect(jsonPath("$.scores").isArray());

            ArgumentCaptor<Viewer> viewer = ArgumentCaptor.forClass(Viewer.class);
            verify(overview).koc(viewer.capture(), eq(6));
            assertThat(viewer.getValue().userId()).isEqualTo(user);
            assertThat(viewer.getValue().role()).isEqualTo("koc");
            assertThat(viewer.getValue().kocProfileId()).isEqualTo(profile);
            assertThat(viewer.getValue().businessProfileId()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"1", "24", "0", "-5", "25", "2147483647"})
        void biên_months_chuyểnNguyênChoService(String months) throws Exception {
            mvc.perform(get(KOC_URL).param("months", months).with(koc())).andExpect(status().isOk());
            verify(overview).koc(any(), eq(Integer.parseInt(months)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "1.0", "2147483648", "--1", "1e3"})
        void saiFormat_months_400(String months) throws Exception {
            mvc.perform(get(KOC_URL).param("months", months).with(koc()))
                    .andExpectAll(badParam("months"));
            verifyNoInteractions(overview);
        }

        @Test
        void quyền_khôngToken_401_vàSaiRole_403() throws Exception {
            mvc.perform(get(KOC_URL)).andExpect(status().isUnauthorized());
            mvc.perform(get(KOC_URL).with(business())).andExpectAll(forbidden());
            mvc.perform(get(KOC_URL).with(admin())).andExpectAll(forbidden());
            verifyNoInteractions(overview);
        }

        @Test
        void quyền_roleChữHoa_vẫnNhậnKoc() throws Exception {
            // SecurityConfig đổi claim role → ROLE_<UPPER>; controller đổi về chữ thường cho Viewer
            mvc.perform(get(KOC_URL).with(as("KOC", UUID.randomUUID(), "koc_profile_id", UUID.randomUUID().toString())))
                    .andExpect(status().isOk());
            ArgumentCaptor<Viewer> viewer = ArgumentCaptor.forClass(Viewer.class);
            verify(overview).koc(viewer.capture(), eq(6));
            assertThat(viewer.getValue().role()).isEqualTo("koc");
        }

        @Test
        void nghiệpVụ_kocThiếuProfile_403() throws Exception {
            when(overview.koc(any(), anyInt()))
                    .thenThrow(new OperationNotPermittedException("Chỉ tài khoản KOC đã có hồ sơ xem được số liệu này"));
            mvc.perform(get(KOC_URL).with(as("koc", UUID.randomUUID(), null, null)))
                    .andExpectAll(forbidden())
                    .andExpect(jsonPath("$.detail").value("Chỉ tài khoản KOC đã có hồ sơ xem được số liệu này"));
        }

        @Test
        void nghiệpVụ_kocProfileClaimSai_truyềnNull() throws Exception {
            mvc.perform(get(KOC_URL).with(as("koc", UUID.randomUUID(), "koc_profile_id", "xyz")))
                    .andExpect(status().isOk());
            ArgumentCaptor<Viewer> viewer = ArgumentCaptor.forClass(Viewer.class);
            verify(overview).koc(viewer.capture(), eq(6));
            assertThat(viewer.getValue().kocProfileId()).isNull();
        }
    }
}
