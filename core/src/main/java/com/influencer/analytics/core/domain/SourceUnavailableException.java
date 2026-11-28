package com.influencer.analytics.core.domain;

/** Service nguồn (campaign / payment) lỗi hoặc không phản hồi — dashboard vẫn trả các số còn lại. */
public class SourceUnavailableException extends RuntimeException {

    private final String source;

    public SourceUnavailableException(String source, String message, Throwable cause) {
        super(message, cause);
        this.source = source;
    }

    public String source() {
        return source;
    }
}
