package com.digitalbank.exception;

import org.springframework.http.HttpStatus;

/**
 * Expected rejection of a request by a business rule. The handler turns it into a problem
 * detail with the given status and title, using the exception message as detail.
 */
public abstract class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String title;

    protected BusinessException(HttpStatus status, String title, String detail) {
        super(detail);
        this.status = status;
        this.title = title;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getTitle() {
        return title;
    }
}
