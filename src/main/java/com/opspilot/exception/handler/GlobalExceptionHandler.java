package com.opspilot.exception.handler;

import com.opspilot.exception.EmailAlreadyInUseException;
import com.opspilot.exception.InvalidSlaPolicyException;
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
import com.opspilot.exception.UserNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(OrganizationAlreadyExistsException.class)
    public ProblemDetail handleOrganizationAlreadyExists(
            OrganizationAlreadyExistsException exception
    ) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "Organization already exists",
                exception.getMessage()
        );
    }

    @ExceptionHandler(EmailAlreadyInUseException.class)
    public ProblemDetail handleEmailAlreadyInUse(
            EmailAlreadyInUseException exception
    ) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "Email already in use",
                exception.getMessage()
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(
            MethodArgumentNotValidException exception
    ) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                "One or more fields are invalid"
        );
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
                exception.getMessage()
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException exception) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                "The request body is invalid or contains an unsupported value"
        );
    }

    @ExceptionHandler(InvalidSlaPolicyException.class)
    public ProblemDetail handleInvalidSlaPolicy(InvalidSlaPolicyException exception) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid SLA policy",
                exception.getMessage()
        );
    }

    @ExceptionHandler({
            TeamNotFoundException.class,
            TeamMemberNotFoundException.class,
            ManagedServiceNotFoundException.class,
            SlaPolicyNotFoundException.class,
            TenantNotFoundException.class,
            TicketNotFoundException.class,
            UserNotFoundException.class
    })
    public ProblemDetail handleResourceNotFound(RuntimeException exception) {
        return buildProblem(
                HttpStatus.NOT_FOUND,
                "Resource not found",
                exception.getMessage()
        );
    }

    @ExceptionHandler(TenantMismatchException.class)
    public ProblemDetail handleTenantMismatch(TenantMismatchException exception) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Tenant mismatch",
                exception.getMessage()
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException exception) {
        return buildProblem(
                HttpStatus.FORBIDDEN,
                "Access denied",
                "You do not have permission to perform this action"
        );
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedException(
            Exception exception
    ) {
        log.error("Unexpected error", exception);

        return buildProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error",
                "An unexpected error occurred"
        );
    }

    private ProblemDetail buildProblem(
            HttpStatus status,
            String title,
            String detail
    ) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(title);
        problem.setDetail(detail);

        return problem;
    }
}
