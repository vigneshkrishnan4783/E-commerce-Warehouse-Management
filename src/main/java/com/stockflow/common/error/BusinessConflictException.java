package com.stockflow.common.error;

import org.springframework.http.HttpStatus;

public class BusinessConflictException extends ApiException {

    public BusinessConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}
