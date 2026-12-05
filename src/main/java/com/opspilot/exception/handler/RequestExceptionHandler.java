package com.opspilot.exception.handler;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Translates problems with the HTTP request itself (malformed body, invalid
 * fields, missing parameters, unsupported method or media type).
 *
 * <p>It runs before {@link GlobalExceptionHandler}, whose catch-all handler
 * would otherwise turn these client errors into HTTP 500.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class RequestExceptionHandler {

    private static final int MAX_ECHOED_VALUE_LENGTH = 100;

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException exception) {
        List<ApiFieldError> errors = new ArrayList<>();

        exception.getBindingResult().getFieldErrors().stream()
                .sorted(Comparator.comparing(FieldError::getField))
                .map(error -> new ApiFieldError(
                        error.getField(),
                        error.getDefaultMessage() != null
                                ? error.getDefaultMessage()
                                : "has an invalid value"
                ))
                .forEach(errors::add);

        exception.getBindingResult().getGlobalErrors().stream()
                .map(error -> new ApiFieldError(
                        "$request",
                        error.getDefaultMessage() != null
                                ? error.getDefaultMessage()
                                : "is invalid"
                ))
                .forEach(errors::add);

        return validationProblem(errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException exception) {
        List<ApiFieldError> errors = exception.getConstraintViolations().stream()
                .sorted(Comparator.comparing(violation -> violation.getPropertyPath().toString()))
                .map(this::toFieldError)
                .toList();

        return validationProblem(errors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException exception) {
        UnrecognizedPropertyException unknownField =
                findCause(exception, UnrecognizedPropertyException.class);
        if (unknownField != null) {
            return invalidFieldProblem(
                    unknownField.getPropertyName(),
                    "is not a recognized field",
                    "Unknown field '" + unknownField.getPropertyName() + "'"
            );
        }

        InvalidFormatException invalidFormat =
                findCause(exception, InvalidFormatException.class);
        if (invalidFormat != null) {
            String field = jacksonField(invalidFormat);
            String message = invalidValueMessage(
                    field,
                    invalidFormat.getValue(),
                    invalidFormat.getTargetType()
            );
            return invalidFieldProblem(field, message, message);
        }

        JacksonException jacksonException = findCause(exception, JacksonException.class);
        if (jacksonException != null && !jacksonException.getPath().isEmpty()) {
            String field = jacksonField(jacksonException);
            return invalidFieldProblem(
                    field,
                    "has an invalid or incompatible value",
                    "Field '" + field + "' has an invalid or incompatible value"
            );
        }

        return ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "Invalid request body",
                "The request body is missing or contains malformed JSON",
                "MALFORMED_REQUEST_BODY"
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
        String message = invalidValueMessage(
                exception.getName(),
                exception.getValue(),
                exception.getRequiredType()
        );
        return invalidFieldProblem(exception.getName(), message, message);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingParameter(MissingServletRequestParameterException exception) {
        String message = "Query parameter '" + exception.getParameterName() + "' is required";
        return invalidFieldProblem(exception.getParameterName(), "is required", message);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ProblemDetail handleEndpointNotFound(Exception exception) {
        return ProblemDetails.of(
                HttpStatus.NOT_FOUND,
                "Endpoint not found",
                "The requested API endpoint does not exist",
                "ENDPOINT_NOT_FOUND"
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotSupported(HttpRequestMethodNotSupportedException exception) {
        String detail = "HTTP method '" + exception.getMethod()
                + "' is not supported for this endpoint";
        String[] supportedMethods = exception.getSupportedMethods();
        if (supportedMethods != null && supportedMethods.length > 0) {
            detail += ". Supported methods: " + String.join(", ", supportedMethods);
        }

        return ProblemDetails.of(
                HttpStatus.METHOD_NOT_ALLOWED,
                "Method not allowed",
                detail,
                "METHOD_NOT_ALLOWED"
        );
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ProblemDetail handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException exception) {
        String mediaType = exception.getContentType() != null
                ? exception.getContentType().toString()
                : "the provided content type";

        return ProblemDetails.of(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Unsupported media type",
                "Media type '" + mediaType + "' is not supported. Use application/json",
                "UNSUPPORTED_MEDIA_TYPE"
        );
    }

    private ProblemDetail validationProblem(List<ApiFieldError> errors) {
        ProblemDetail problem = ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                validationDetail(errors.size()),
                "VALIDATION_FAILED"
        );
        problem.setProperty("errors", errors);
        return problem;
    }

    private ProblemDetail invalidFieldProblem(String field, String fieldMessage, String detail) {
        ProblemDetail problem = ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                detail,
                "INVALID_FIELD_VALUE"
        );
        problem.setProperty("errors", List.of(new ApiFieldError(field, fieldMessage)));
        return problem;
    }

    private ApiFieldError toFieldError(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath().toString();
        int separator = path.lastIndexOf('.');
        String field = separator >= 0 ? path.substring(separator + 1) : path;

        return new ApiFieldError(field, violation.getMessage());
    }

    private String validationDetail(int errorCount) {
        return errorCount == 1
                ? "Validation failed for 1 field"
                : "Validation failed for " + errorCount + " fields";
    }

    private String jacksonField(JacksonException exception) {
        return exception.getPath().stream()
                .map(reference -> reference.getPropertyName() != null
                        ? reference.getPropertyName()
                        : "[" + reference.getIndex() + "]")
                .reduce((parent, child) -> parent + "." + child)
                .orElse("requestBody");
    }

    private String invalidValueMessage(String field, Object value, Class<?> requiredType) {
        if (requiredType == UUID.class) {
            return "Field '" + field + "' must be a valid UUID";
        }

        if (requiredType != null && requiredType.isEnum()) {
            String allowedValues = String.join(
                    ", ",
                    Arrays.stream(requiredType.getEnumConstants())
                            .map(Object::toString)
                            .toList()
            );
            return "Field '" + field + "' has unsupported value '"
                    + safeValue(value) + "'. Allowed values: " + allowedValues;
        }

        String type = requiredType != null
                ? requiredType.getSimpleName()
                : "the expected type";
        return "Field '" + field + "' must be a valid " + type;
    }

    private String safeValue(Object value) {
        String text = String.valueOf(value);
        return text.length() <= MAX_ECHOED_VALUE_LENGTH
                ? text
                : text.substring(0, MAX_ECHOED_VALUE_LENGTH) + "...";
    }

    private <T extends Throwable> T findCause(Throwable exception, Class<T> type) {
        Throwable current = exception;
        while (current != null) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            current = current.getCause();
        }
        return null;
    }
}
