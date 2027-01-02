package com.influencer.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Converter JSON của Spring MVC không ép số/boolean thành chuỗi; ObjectMapper dùng chung
 * (RestClient gọi campaign/payment-service) vẫn giữ mặc định.
 */
@SpringBootTest(properties = "app.security.jwk-set-uri=http://localhost:1/jwks.json")
class StrictJsonMvcConfigTest {

    record Body(String name, BigDecimal amount, Integer count, List<String> tags, Map<String, String> meta, Inner inner) {}

    record Inner(String code) {}

    @Autowired
    RequestMappingHandlerAdapter adapter;

    @Autowired
    ObjectMapper sharedMapper;

    private MappingJackson2HttpMessageConverter mvcJson() {
        return adapter.getMessageConverters().stream()
                .filter(MappingJackson2HttpMessageConverter.class::isInstance)
                .map(MappingJackson2HttpMessageConverter.class::cast)
                .findFirst().orElseThrow();
    }

    private Body read(String json) throws Exception {
        MockHttpInputMessage in = new MockHttpInputMessage(json.getBytes(StandardCharsets.UTF_8));
        in.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return (Body) mvcJson().read(Body.class, in);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"name\":3123456789}",
            "{\"name\":12345678}",
            "{\"name\":1.5}",
            "{\"name\":true}",
            "{\"name\":false}",
            "{\"tags\":[\"a\",1]}",
            "{\"meta\":{\"k\":2}}",
            "{\"inner\":{\"code\":7}}"
    })
    void so_hoac_boolean_vao_field_chuoi_bi_tu_choi(String json) {
        assertThatThrownBy(() -> read(json)).isInstanceOf(HttpMessageNotReadableException.class);
    }

    @Test
    void chuoi_hop_le_va_chuoi_vao_field_so_van_doc_duoc() throws Exception {
        Body b = read("{\"name\":\"3123456789\",\"amount\":\"1000\",\"count\":\"3\",\"tags\":[\"a\"],"
                + "\"meta\":{\"k\":\"v\"},\"inner\":{\"code\":\"X\"}}");
        assertThat(b.name()).isEqualTo("3123456789");
        assertThat(b.amount()).isEqualByComparingTo("1000");
        assertThat(b.count()).isEqualTo(3);
        assertThat(b.tags()).containsExactly("a");
        assertThat(b.inner().code()).isEqualTo("X");
    }

    @Test
    void null_vao_field_chuoi_van_nhan() throws Exception {
        assertThat(read("{\"name\":null}").name()).isNull();
    }

    @Test
    void object_mapper_dung_chung_khong_bi_doi() throws Exception {
        assertThat(sharedMapper.readValue("{\"name\":123}", Body.class).name()).isEqualTo("123");
        assertThat(mvcJson().getObjectMapper()).isNotSameAs(sharedMapper);
    }
}
