package com.opspilot.exception.handler;

import com.opspilot.exception.EmailAlreadyInUseException;
import com.opspilot.exception.IncidentNotFoundException;
import com.opspilot.exception.InvalidAiAnalysisStateException;
import com.opspilot.exception.InvalidAttachmentStateException;
import com.opspilot.exception.InvalidDashboardFilterException;
import com.opspilot.exception.InvalidIncidentQueryException;
import com.opspilot.exception.InvalidIncidentStateException;
import com.opspilot.exception.InvalidInvitationException;
import com.opspilot.exception.InvalidProfilePasswordException;
import com.opspilot.exception.InvalidSlaPolicyException;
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
import com.opspilot.exception.TicketAiAnalysisNotFoundException;
import com.opspilot.exception.TicketAttachmentNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.TicketSlaAlertNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.UUID;

/**
 * Translates domain, security and unexpected errors into RFC 7807 responses.
 *
 * <p>Domain exceptions stay free of HTTP concerns; the status, title and code
 * of each one are decided here and are part of the API contract. Problems with
 * the request itself are handled by {@link RequestExceptionHandler}.
 *
 * <p>This advice has the lowest precedence because it contains the catch-all
 * {@code Exception} handler.
 */
@Order(Ordered.LOWEST_PRECEDENCE)
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ---- 400 Bad Request -------------------------------------------------

    @ExceptionHandler(InvalidIncidentQueryException.class)
    public ProblemDetail handleInvalidIncidentQuery(InvalidIncidentQueryException exception) {
        return badRequest("Invalid incident query", exception, "INVALID_INCIDENT_QUERY");
    }

    @ExceptionHandler(InvalidProfilePasswordException.class)
    public ProblemDetail handleInvalidProfilePassword(InvalidProfilePasswordException exception) {
        return badRequest("Invalid password change", exception, "INVALID_PASSWORD_CHANGE");
    }

    @ExceptionHandler(InvalidSlaPolicyException.class)
    public ProblemDetail handleInvalidSlaPolicy(InvalidSlaPolicyException exception) {
        return badRequest("Invalid SLA policy", exception, "INVALID_SLA_POLICY");
    }

    @ExceptionHandler(InvalidInvitationException.class)
    public ProblemDetail handleInvalidInvitation(InvalidInvitationException exception) {
        return badRequest("Invalid invitation", exception, "INVALID_INVITATION");
    }

    @ExceptionHandler(InvalidDashboardFilterException.class)
    public ProblemDetail handleInvalidDashboardFilter(InvalidDashboardFilterException exception) {
        return badRequest("Invalid dashboard filter", exception, "INVALID_DASHBOARD_FILTER");
    }

    @ExceptionHandler(TenantMismatchException.class)
    public ProblemDetail handleTenantMismatch(TenantMismatchException exception) {
        return badRequest("Tenant mismatch", exception, "TENANT_MISMATCH");
    }

    // ---- 401 / 403 -------------------------------------------------------

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthenticationFailure(AuthenticationException exception) {
        return ProblemDetails.of(
                HttpStatus.UNAUTHORIZED,
                "Authentication failed",
                "Email or password is invalid",
                "INVALID_CREDENTIALS"
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException exception) {
        return ProblemDetails.of(
                HttpStatus.FORBIDDEN,
                "Access denied",
                "You do not have permission to perform this action",
                "ACCESS_DENIED"
        );
    }

    // ---- 404 Not Found ---------------------------------------------------

    @ExceptionHandler(IncidentNotFoundException.class)
    public ProblemDetail handleIncidentNotFound(IncidentNotFoundException exception) {
        return ProblemDetails.of(
                HttpStatus.NOT_FOUND,
                "Incident not found",
                exception.getMessage(),
                "INCIDENT_NOT_FOUND"
        );
    }

    @ExceptionHandler({
            TeamNotFoundException.class,
            TeamMemberNotFoundException.class,
            ManagedServiceNotFoundException.class,
            SlaPolicyNotFoundException.class,
            TenantNotFoundException.class,
            TicketNotFoundException.class,
            TicketAiAnalysisNotFoundException.class,
            TicketAttachmentNotFoundException.class,
            TicketSlaAlertNotFoundException.class,
            UserNotFoundException.class
    })
    public ProblemDetail handleResourceNotFound(RuntimeException exception) {
        return ProblemDetails.of(
                HttpStatus.NOT_FOUND,
                "Resource not found",
                exception.getMessage(),
                "RESOURCE_NOT_FOUND"
        );
    }

    // ---- 409 Conflict ----------------------------------------------------

    @ExceptionHandler(InvalidIncidentStateException.class)
    public ProblemDetail handleInvalidIncidentState(InvalidIncidentStateException exception) {
        return conflict("Invalid incident state", exception, "INVALID_INCIDENT_STATE");
    }

    @ExceptionHandler(InvalidTicketStateException.class)
    public ProblemDetail handleInvalidTicketState(InvalidTicketStateException exception) {
        return conflict("Invalid ticket state", exception, "INVALID_TICKET_STATE");
    }

    @ExceptionHandler(InvalidAttachmentStateException.class)
    public ProblemDetail handleInvalidAttachmentState(InvalidAttachmentStateException exception) {
        return conflict("Invalid attachment state", exception, "INVALID_ATTACHMENT_STATE");
    }

    @ExceptionHandler(InvalidAiAnalysisStateException.class)
    public ProblemDetail handleInvalidAiAnalysisState(InvalidAiAnalysisStateException exception) {
        return conflict("Invalid AI analysis state", exception, "INVALID_AI_ANALYSIS_STATE");
    }

    @ExceptionHandler(OrganizationAlreadyExistsException.class)
    public ProblemDetail handleOrganizationAlreadyExists(OrganizationAlreadyExistsException exception) {
        return conflict("Organization already exists", exception, "ORGANIZATION_ALREADY_EXISTS");
    }

    @ExceptionHandler(EmailAlreadyInUseException.class)
    public ProblemDetail handleEmailAlreadyInUse(EmailAlreadyInUseException exception) {
        return conflict("Email already in use", exception, "EMAIL_ALREADY_IN_USE");
    }

    @ExceptionHandler({
            TeamAlreadyExistsException.class,
            TeamMemberAlreadyExistsException.class,
            ManagedServiceAlreadyExistsException.class,
            SlaPolicyAlreadyExistsException.class
    })
    public ProblemDetail handleResourceConflict(RuntimeException exception) {
        return conflict("Resource already exists", exception, "RESOURCE_ALREADY_EXISTS");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        log.warn("Data integrity conflict: {}", exception.getMostSpecificCause().getMessage());

        return ProblemDetails.of(
                HttpStatus.CONFLICT,
                "Operation conflicts with existing data",
                "The resource cannot be changed because it is duplicated or referenced by other data",
                "DATA_INTEGRITY_CONFLICT"
        );
    }

    // ---- 500 Internal Server Error (catch-all) ---------------------------

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedException(Exception exception) {
        UUID errorId = UUID.randomUUID();
        log.error("Unexpected error. errorId={}", errorId, exception);

        ProblemDetail problem = ProblemDetails.of(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error",
                "An unexpected error occurred. Contact support with the provided error ID",
                "INTERNAL_ERROR"
        );
        problem.setProperty("errorId", errorId.toString());
        return problem;
    }

    private ProblemDetail badRequest(String title, RuntimeException exception, String code) {
        return ProblemDetails.of(HttpStatus.BAD_REQUEST, title, exception.getMessage(), code);
    }

    private ProblemDetail conflict(String title, RuntimeException exception, String code) {
        return ProblemDetails.of(HttpStatus.CONFLICT, title, exception.getMessage(), code);
    }
}
