package com.opspilot.exception.handler;

import com.opspilot.exception.EmailAlreadyInUseException;
import com.opspilot.exception.InvalidSlaPolicyException;
import com.opspilot.exception.InvalidInvitationException;
import com.opspilot.exception.InvalidTicketStateException;
import com.opspilot.exception.ManagedServiceAlreadyExistsException;
import com.opspilot.exception.ManagedServiceNotFoundException;
import com.opspilot.exception.OrganizationAlreadyExistsException;
import com.opspilot.exception.SlaPolicyAlreadyExistsException;
import com.opspilot.exception.SlaPolicyNotFoundException;
import com.opspilot.exception.TeamAlreadyExistsException;
import com.opspilot.exception.TeamMemberAlreadyExistsException;
import com.opspilot.exception.TeamMemberNotFoundException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.exception.TenantMismatchException;
import com.opspilot.exception.TenantNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.TicketSlaAlertNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.exception.InvalidProfilePasswordException;
import com.opspilot.exception.IncidentNotFoundException;
import com.opspilot.exception.InvalidIncidentStateException;
import com.opspilot.exception.InvalidIncidentQueryException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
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
import java.util.NoSuchElementException;
import java.io.UncheckedIOException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NoSuchElementException.class)
    public ProblemDetail handleMissingResource(NoSuchElementException exception) {
        return buildProblem(HttpStatus.NOT_FOUND, "Resource not found", exception.getMessage(), "RESOURCE_NOT_FOUND");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleInvalidArgument(IllegalArgumentException exception) {
        return buildProblem(HttpStatus.BAD_REQUEST, "Invalid request", exception.getMessage(), "INVALID_REQUEST");
    }

    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail handleInvalidOperation(IllegalStateException exception) {
        return buildProblem(HttpStatus.CONFLICT, "Operation not allowed", exception.getMessage(), "OPERATION_NOT_ALLOWED");
    }

    @ExceptionHandler(UncheckedIOException.class)
    public ProblemDetail handleStorageFailure(UncheckedIOException exception) {
        return buildProblem(HttpStatus.SERVICE_UNAVAILABLE, "Storage unavailable", "The attachment storage is temporarily unavailable", "STORAGE_UNAVAILABLE");
    }

    @ExceptionHandler(IncidentNotFoundException.class)
    public ProblemDetail handleIncidentNotFound(IncidentNotFoundException exception) {
        return buildProblem(HttpStatus.NOT_FOUND, "Incident not found", exception.getMessage(), "INCIDENT_NOT_FOUND");
    }

    @ExceptionHandler(InvalidIncidentStateException.class)
    public ProblemDetail handleInvalidIncidentState(InvalidIncidentStateException exception) {
        return buildProblem(HttpStatus.CONFLICT, "Invalid incident state", exception.getMessage(), "INVALID_INCIDENT_STATE");
    }

    @ExceptionHandler(InvalidIncidentQueryException.class)
    public ProblemDetail handleInvalidIncidentQuery(InvalidIncidentQueryException exception) {
        return buildProblem(HttpStatus.BAD_REQUEST, "Invalid incident query", exception.getMessage(), "INVALID_INCIDENT_QUERY");
    }

    private static final Logger log =
            LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(InvalidProfilePasswordException.class)
    public ProblemDetail handleInvalidProfilePassword(InvalidProfilePasswordException exception) {
        return buildProblem(HttpStatus.BAD_REQUEST, "Invalid password change", exception.getMessage(), "INVALID_PASSWORD_CHANGE");
    }

    @ExceptionHandler(OrganizationAlreadyExistsException.class)
    public ProblemDetail handleOrganizationAlreadyExists(
            OrganizationAlreadyExistsException exception
    ) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "Organization already exists",
                exception.getMessage(),
                "ORGANIZATION_ALREADY_EXISTS"
        );
    }

    @ExceptionHandler(EmailAlreadyInUseException.class)
    public ProblemDetail handleEmailAlreadyInUse(
            EmailAlreadyInUseException exception
    ) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "Email already in use",
                exception.getMessage(),
                "EMAIL_ALREADY_IN_USE"
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(
            MethodArgumentNotValidException exception
    ) {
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

        ProblemDetail problem = buildProblem(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                validationDetail(errors.size()),
                "VALIDATION_FAILED"
        );
        problem.setProperty("errors", errors);

        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(
            ConstraintViolationException exception
    ) {
        List<ApiFieldError> errors = exception.getConstraintViolations().stream()
                .sorted(Comparator.comparing(violation ->
                        violation.getPropertyPath().toString()))
                .map(this::toFieldError)
                .toList();

        ProblemDetail problem = buildProblem(
                HttpStatus.BAD_REQUEST,
                "Request validation failed",
                validationDetail(errors.size()),
                "VALIDATION_FAILED"
        );
        problem.setProperty("errors", errors);

        return problem;
    }

    @ExceptionHandler({
            TeamAlreadyExistsException.class,
            TeamMemberAlreadyExistsException.class,
            ManagedServiceAlreadyExistsException.class,
            SlaPolicyAlreadyExistsException.class
    })
    public ProblemDetail handleResourceConflict(RuntimeException exception) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "Resource already exists",
                exception.getMessage(),
                "RESOURCE_ALREADY_EXISTS"
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(
            DataIntegrityViolationException exception
    ) {
        log.warn("Data integrity conflict: {}", exception.getMostSpecificCause().getMessage());

        return buildProblem(
                HttpStatus.CONFLICT,
                "Operation conflicts with existing data",
                "The resource cannot be changed because it is duplicated or referenced by other data",
                "DATA_INTEGRITY_CONFLICT"
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableMessage(
            HttpMessageNotReadableException exception
    ) {
        UnrecognizedPropertyException unknownField = findCause(
                exception,
                UnrecognizedPropertyException.class
        );
        if (unknownField != null) {
            return invalidFieldProblem(
                    unknownField.getPropertyName(),
                    "is not a recognized field",
                    "Unknown field '" + unknownField.getPropertyName() + "'"
            );
        }

        InvalidFormatException invalidFormat = findCause(
                exception,
                InvalidFormatException.class
        );
        if (invalidFormat != null) {
            String field = jacksonField(invalidFormat);
            String message = invalidValueMessage(
                    field,
                    invalidFormat.getValue(),
                    invalidFormat.getTargetType()
            );

            return invalidFieldProblem(field, message, message);
        }

        JacksonException jacksonException = findCause(
                exception,
                JacksonException.class
        );
        if (jacksonException != null && !jacksonException.getPath().isEmpty()) {
            String field = jacksonField(jacksonException);
            return invalidFieldProblem(
                    field,
                    "has an invalid or incompatible value",
                    "Field '" + field + "' has an invalid or incompatible value"
            );
        }

        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid request body",
                "The request body is missing or contains malformed JSON",
                "MALFORMED_REQUEST_BODY"
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(
            MethodArgumentTypeMismatchException exception
    ) {
        String message = invalidValueMessage(
                exception.getName(),
                exception.getValue(),
                exception.getRequiredType()
        );

        return invalidFieldProblem(exception.getName(), message, message);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingParameter(
            MissingServletRequestParameterException exception
    ) {
        String message = "Query parameter '" + exception.getParameterName()
                + "' is required";

        return invalidFieldProblem(
                exception.getParameterName(),
                "is required",
                message
        );
    }

    @ExceptionHandler(InvalidSlaPolicyException.class)
    public ProblemDetail handleInvalidSlaPolicy(
            InvalidSlaPolicyException exception
    ) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid SLA policy",
                exception.getMessage(),
                "INVALID_SLA_POLICY"
        );
    }

    @ExceptionHandler(InvalidInvitationException.class)
    public ProblemDetail handleInvalidInvitation(
            InvalidInvitationException exception
    ) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid invitation",
                exception.getMessage(),
                "INVALID_INVITATION"
        );
    }

    @ExceptionHandler(InvalidTicketStateException.class)
    public ProblemDetail handleInvalidTicketState(
            InvalidTicketStateException exception
    ) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "Invalid ticket state",
                exception.getMessage(),
                "INVALID_TICKET_STATE"
        );
    }

    @ExceptionHandler({
            TeamNotFoundException.class,
            TeamMemberNotFoundException.class,
            ManagedServiceNotFoundException.class,
            SlaPolicyNotFoundException.class,
            TenantNotFoundException.class,
            TicketNotFoundException.class,
            TicketSlaAlertNotFoundException.class,
            UserNotFoundException.class
    })
    public ProblemDetail handleResourceNotFound(RuntimeException exception) {
        return buildProblem(
                HttpStatus.NOT_FOUND,
                "Resource not found",
                exception.getMessage(),
                "RESOURCE_NOT_FOUND"
        );
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ProblemDetail handleEndpointNotFound(Exception exception) {
        return buildProblem(
                HttpStatus.NOT_FOUND,
                "Endpoint not found",
                "The requested API endpoint does not exist",
                "ENDPOINT_NOT_FOUND"
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception
    ) {
        String[] supportedMethods = exception.getSupportedMethods();
        String detail = "HTTP method '" + exception.getMethod()
                + "' is not supported for this endpoint";
        if (supportedMethods != null && supportedMethods.length > 0) {
            detail += ". Supported methods: " + String.join(", ", supportedMethods);
        }

        return buildProblem(
                HttpStatus.METHOD_NOT_ALLOWED,
                "Method not allowed",
                detail,
                "METHOD_NOT_ALLOWED"
        );
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ProblemDetail handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException exception
    ) {
        String mediaType = exception.getContentType() != null
                ? exception.getContentType().toString()
                : "the provided content type";

        return buildProblem(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Unsupported media type",
                "Media type '" + mediaType + "' is not supported. Use application/json",
                "UNSUPPORTED_MEDIA_TYPE"
        );
    }

    @ExceptionHandler(TenantMismatchException.class)
    public ProblemDetail handleTenantMismatch(
            TenantMismatchException exception
    ) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Tenant mismatch",
                exception.getMessage(),
                "TENANT_MISMATCH"
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException exception) {
        return buildProblem(
                HttpStatus.FORBIDDEN,
                "Access denied",
                "You do not have permission to perform this action",
                "ACCESS_DENIED"
        );
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthenticationFailure(
            AuthenticationException exception
    ) {
        return buildProblem(
                HttpStatus.UNAUTHORIZED,
                "Authentication failed",
                "Email or password is invalid",
                "INVALID_CREDENTIALS"
        );
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedException(Exception exception) {
        UUID errorId = UUID.randomUUID();
        log.error("Unexpected error. errorId={}", errorId, exception);

        ProblemDetail problem = buildProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error",
                "An unexpected error occurred. Contact support with the provided error ID",
                "INTERNAL_ERROR"
        );
        problem.setProperty("errorId", errorId.toString());

        return problem;
    }

    private ProblemDetail invalidFieldProblem(
            String field,
            String fieldMessage,
            String detail
    ) {
        ProblemDetail problem = buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                detail,
                "INVALID_FIELD_VALUE"
        );
        problem.setProperty("errors", List.of(
                new ApiFieldError(field, fieldMessage)
        ));

        return problem;
    }

    private ProblemDetail buildProblem(
            HttpStatus status,
            String title,
            String detail,
            String code
    ) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(title);
        problem.setDetail(detail);
        problem.setProperty("code", code);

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

    private String invalidValueMessage(
            String field,
            Object value,
            Class<?> requiredType
    ) {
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
        return text.length() <= 100
                ? text
                : text.substring(0, 100) + "...";
    }

    private <T extends Throwable> T findCause(
            Throwable exception,
            Class<T> type
    ) {
        Throwable current = exception;
        while (current != null) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            current = current.getCause();
        }

        return null;
    }

    public record ApiFieldError(String field, String message) {
    }
}
