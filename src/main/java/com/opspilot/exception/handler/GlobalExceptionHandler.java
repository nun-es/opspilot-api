package com.opspilot.exception.handler;

import com.opspilot.exception.EmailAlreadyInUseException;
import com.opspilot.exception.OrganizationAlreadyExistsException;
import com.opspilot.exception.TeamAlreadyExistsException;
import com.opspilot.exception.TeamMemberAlreadyExistsException;
import com.opspilot.exception.TeamMemberNotFoundException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.exception.TenantMismatchException;
import com.opspilot.exception.TenantNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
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

    @ExceptionHandler({TeamAlreadyExistsException.class, TeamMemberAlreadyExistsException.class})
    public ProblemDetail handleTeamConflict(RuntimeException exception) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "Resource already exists",
                exception.getMessage()
        );
    }

    @ExceptionHandler({
            TeamNotFoundException.class,
            TeamMemberNotFoundException.class,
            TenantNotFoundException.class,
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
