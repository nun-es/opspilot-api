package com.opspilot.exception.handler;

import com.opspilot.exception.EmailAlreadyInUseException;
import com.opspilot.exception.OrganizationAlreadyExistsException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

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