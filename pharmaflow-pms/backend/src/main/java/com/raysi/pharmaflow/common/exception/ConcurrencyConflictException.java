package com.raysi.pharmaflow.common.exception;

import org.springframework.http.HttpStatus;

public class ConcurrencyConflictException extends ApiException {

    public ConcurrencyConflictException(String message) {
        super(HttpStatus.CONFLICT, "CONCURRENCY_CONFLICT", message);
    }
}
