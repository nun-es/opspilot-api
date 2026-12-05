package com.opspilot.exception.handler;

/** One invalid field reported in the {@code errors} property of a problem response. */
public record ApiFieldError(String field, String message) {
}
