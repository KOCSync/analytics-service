package com.influencer.analytics.api.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Body JSON của REST API: số hoặc boolean gửi vào field String → 400 ({@code "taxCode":3123456789},
 * {@code "note":true}), không lặng lẽ đổi thành chuỗi. Chiều ngược lại (chuỗi "1000" vào field số) giữ nguyên.
 * <p>
 * Chỉ áp cho converter của Spring MVC: thay bằng converter mới dùng bản copy của ObjectMapper, không sửa
 * converter/ObjectMapper dùng chung mà RestClient gọi service khác đang dùng.
 */
@Configuration
public class StrictJsonMvcConfig implements WebMvcConfigurer {

    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        for (int i = 0; i < converters.size(); i++) {
            if (converters.get(i) instanceof MappingJackson2HttpMessageConverter jackson) {
                MappingJackson2HttpMessageConverter replacement =
                        new MappingJackson2HttpMessageConverter(strictTextual(jackson.getObjectMapper()));
                replacement.setSupportedMediaTypes(jackson.getSupportedMediaTypes());
                converters.set(i, replacement);
            }
        }
    }

    /** Bản copy của {@code base}, từ chối số nguyên, số thực và boolean khi đích là String. */
    static ObjectMapper strictTextual(ObjectMapper base) {
        ObjectMapper strict = base.copy();
        strict.coercionConfigFor(LogicalType.Textual)
                .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
        return strict;
    }
}
