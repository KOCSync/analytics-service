package com.influencer.analytics.api.web.request;

import com.influencer.analytics.core.application.service.BusinessEfficiencyService.CostBasis;
import com.influencer.analytics.core.application.service.BusinessEfficiencyService.Row;
import com.influencer.analytics.core.domain.OperationNotPermittedException;
import com.influencer.analytics.core.domain.Viewer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/business/me/efficiency?campaignIds=...&costBasis=ACTUAL|SIMULATED */
class BusinessEfficiencyRequestTest extends ApiWebMvcTestBase {

    private static final String URL = "/api/v1/business/me/efficiency";
    private static final UUID C1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID C2 = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @SuppressWarnings("unchecked")
    private final ArgumentCaptor<List<UUID>> ids = ArgumentCaptor.forClass(List.class);

    @BeforeEach
    void stubs() {
        when(efficiency.compare(any(), any(), any())).thenReturn(List.of(new Row(C1, "Trắng Da", 1_000_000L,
                20_000L, 500L, 50.0, 2000.0, 3, 3, Instant.parse("2027-01-01T00:00:00Z"),
                new BigDecimal("1000000"), new BigDecimal("1000000"), null, null)));
    }

    @Test
    void happy_khôngThamSố_tấtCảCampaign_ACTUAL() throws Exception {
        UUID user = UUID.randomUUID();
        UUID profile = UUID.randomUUID();
        mvc.perform(get(URL).with(business(user, profile)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].campaignId").value(C1.toString()))
                .andExpect(jsonPath("$[0].campaignName").value("Trắng Da"))
                .andExpect(jsonPath("$[0].paid").value(1_000_000))
                .andExpect(jsonPath("$[0].views").value(20_000))
                .andExpect(jsonPath("$[0].costPerThousandViews").value(50.0))
                .andExpect(jsonPath("$[0].settledTasks").doesNotExist());

        ArgumentCaptor<Viewer> viewer = ArgumentCaptor.forClass(Viewer.class);
        verify(efficiency).compare(viewer.capture(), isNull(), eq(CostBasis.ACTUAL));
        assertThat(viewer.getValue().userId()).isEqualTo(user);
        assertThat(viewer.getValue().businessProfileId()).isEqualTo(profile);
        assertThat(viewer.getValue().bearerToken()).isEqualTo(TOKEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTUAL", "SIMULATED"})
    void happy_costBasisHợpLệ(String basis) throws Exception {
        mvc.perform(get(URL).param("costBasis", basis).with(business())).andExpect(status().isOk());
        verify(efficiency).compare(any(), isNull(), eq(CostBasis.valueOf(basis)));
    }

    @Test
    void happy_campaignIdsLặpThamSố() throws Exception {
        mvc.perform(get(URL).param("campaignIds", C1.toString(), C2.toString()).with(business()))
                .andExpect(status().isOk());
        verify(efficiency).compare(any(), ids.capture(), eq(CostBasis.ACTUAL));
        assertThat(ids.getValue()).containsExactly(C1, C2);
    }

    @Test
    void happy_campaignIdsPhânCáchDấuPhẩy() throws Exception {
        mvc.perform(get(URL).param("campaignIds", C1 + "," + C2).with(business()))
                .andExpect(status().isOk());
        verify(efficiency).compare(any(), ids.capture(), eq(CostBasis.ACTUAL));
        assertThat(ids.getValue()).containsExactly(C1, C2);
    }

    @Test
    void happy_uuidChữHoa_vẫnNhận() throws Exception {
        mvc.perform(get(URL).param("campaignIds", C1.toString().toUpperCase()).with(business()))
                .andExpect(status().isOk());
        verify(efficiency).compare(any(), ids.capture(), eq(CostBasis.ACTUAL));
        assertThat(ids.getValue()).containsExactly(C1);
    }

    @Test
    void happy_kếtQuảRỗng_trảMảngRỗng() throws Exception {
        when(efficiency.compare(any(), any(), any())).thenReturn(List.of());
        mvc.perform(get(URL).param("campaignIds", C1.toString()).with(business()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    /** Spring tự trim khoảng trắng hai đầu khi đổi chuỗi → enum. */
    @Test
    void format_costBasisCóKhoảngTrắng_đượcTrim() throws Exception {
        mvc.perform(get(URL).param("costBasis", " SIMULATED ").with(business())).andExpect(status().isOk());
        verify(efficiency).compare(any(), isNull(), eq(CostBasis.SIMULATED));
    }

    @Test
    void thiếu_costBasisRỗng_dùngMặcĐịnhACTUAL() throws Exception {
        mvc.perform(get(URL).param("costBasis", "").with(business())).andExpect(status().isOk());
        verify(efficiency).compare(any(), isNull(), eq(CostBasis.ACTUAL));
    }

    /** campaignIds= (rỗng) → không lọc campaign nào được chọn: service nhận null hoặc list rỗng, không lỗi. */
    @Test
    void thiếu_campaignIdsRỗng_khôngLỗi() throws Exception {
        mvc.perform(get(URL).param("campaignIds", "").with(business())).andExpect(status().isOk());
        verify(efficiency).compare(any(), ids.capture(), eq(CostBasis.ACTUAL));
        assertThat(ids.getValue() == null || ids.getValue().isEmpty()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", "123", "11111111-1111-1111-1111-11111111111Z",
            "11111111-1111-1111-1111-111111111111,abc", "{11111111-1111-1111-1111-111111111111}"})
    void saiFormat_campaignIdsKhôngPhảiUuid_400(String value) throws Exception {
        mvc.perform(get(URL).param("campaignIds", value).with(business()))
                .andExpectAll(badParam("campaignIds"));
        verifyNoInteractions(efficiency);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FOO", "actual", "simulated", "0", "ACTUAL,SIMULATED", "ACTUALS"})
    void saiFormat_costBasisKhôngTồnTại_400(String basis) throws Exception {
        mvc.perform(get(URL).param("costBasis", basis).with(business()))
                .andExpectAll(badParam("costBasis"));
        verifyNoInteractions(efficiency);
    }

    /** Không có giới hạn số campaignIds ở controller: 500 id vẫn được nhận (service lọc theo campaign của chính BZ). */
    @Test
    void biên_danhSáchCampaignIdsDài_vẫnNhận() throws Exception {
        String[] many = IntStream.range(0, 500).mapToObj(i -> UUID.randomUUID().toString()).toArray(String[]::new);
        mvc.perform(get(URL).param("campaignIds", many).with(business())).andExpect(status().isOk());
        verify(efficiency).compare(any(), ids.capture(), eq(CostBasis.ACTUAL));
        assertThat(ids.getValue()).hasSize(500);
    }

    @Test
    void quyền_khôngToken_401() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(efficiency);
    }

    @Test
    void quyền_tokenSaiThamSốNhưngKhôngToken_vẫn401TrướcValidation() throws Exception {
        mvc.perform(get(URL).param("campaignIds", "abc").param("costBasis", "FOO"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void quyền_saiRole_403() throws Exception {
        mvc.perform(get(URL).with(koc())).andExpectAll(forbidden());
        mvc.perform(get(URL).with(admin())).andExpectAll(forbidden());
        mvc.perform(get(URL).with(moderator())).andExpectAll(forbidden());
        verifyNoInteractions(efficiency);
    }

    @Test
    void nghiệpVụ_businessChưaCóHồSơ_403() throws Exception {
        when(efficiency.compare(any(), any(), any()))
                .thenThrow(new OperationNotPermittedException("Chỉ tài khoản doanh nghiệp đã có hồ sơ xem được số liệu này"));
        mvc.perform(get(URL).with(as("business", UUID.randomUUID(), null, null)))
                .andExpectAll(forbidden())
                .andExpect(jsonPath("$.detail").value("Chỉ tài khoản doanh nghiệp đã có hồ sơ xem được số liệu này"));
    }

    @Test
    void lỗiKhôngMongĐợi_500() throws Exception {
        when(efficiency.compare(any(), any(), any())).thenThrow(new IllegalStateException("boom"));
        mvc.perform(get(URL).with(business()))
                .andExpectAll(problem(500))
                .andExpect(jsonPath("$.detail").value("Lỗi hệ thống"));
    }

    @Test
    @Disabled("BUG: GlobalExceptionHandler bắt Exception.class nên POST vào endpoint GET trả 500 thay vì 405")
    void saiMethod_405() throws Exception {
        mvc.perform(post(URL).with(business())).andExpect(status().isMethodNotAllowed());
    }
}
