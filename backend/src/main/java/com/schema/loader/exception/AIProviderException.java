package com.schema.loader.exception;

import org.springframework.http.HttpStatus;

public class AIProviderException extends RuntimeException {

    private final HttpStatus status;

    public AIProviderException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }

    public AIProviderException(String message, HttpStatus status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
