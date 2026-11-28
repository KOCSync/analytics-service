package com.influencer.analytics.core.domain;

/** Người xem không có quyền xem số liệu này (403). */
public class OperationNotPermittedException extends RuntimeException {

    public OperationNotPermittedException(String message) {
        super(message);
    }
}
