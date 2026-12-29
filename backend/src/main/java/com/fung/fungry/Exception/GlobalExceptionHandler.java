package com.fung.fungry.Exception;

import com.stripe.exception.StripeException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Date;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(FungryBaseException.class)
    public ResponseEntity<ErrorResponse> FungryBase(FungryBaseException fungryBaseException, HttpServletRequest request)
    {
        ErrorResponse response=new ErrorResponse();
        response.setErrorCode(fungryBaseException.getErrorCode());
        response.setMessage(fungryBaseException.getMessage());
        response.setErrorStatus(fungryBaseException.getErrorStatus());
        response.setTimeStamp(new Date());
        response.setPath(request.getRequestURI());

        return new ResponseEntity<>(response,fungryBaseException.getErrorStatus());
    }

    // Thrown when a @PreAuthorize check fails (e.g. a non-admin calling /admin/**)
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> accessDenied(AccessDeniedException exception, HttpServletRequest request)
    {
        ErrorResponse response=new ErrorResponse();
        response.setErrorCode("FORBIDDEN");
        response.setMessage("You don't have permission to do this");
        response.setErrorStatus(HttpStatus.FORBIDDEN);
        response.setTimeStamp(new Date());
        response.setPath(request.getRequestURI());

        return new ResponseEntity<>(response,HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));

        return buildErrorResponse("VALIDATION_ERROR", message, HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        String message = ex.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.joining("; "));

        return buildErrorResponse("VALIDATION_ERROR", message, HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleMalformedJson(HttpMessageNotReadableException ex, HttpServletRequest request) {
        return buildErrorResponse("BAD_REQUEST", "Malformed JSON request body", HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Data integrity violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return buildErrorResponse("CONFLICT", "Resource already exists or violates a data constraint", HttpStatus.CONFLICT, request);
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    public ResponseEntity<ErrorResponse> handleDatabaseUnavailable(Exception ex, HttpServletRequest request) {
        log.error("Database unavailable on {}: {}", request.getRequestURI(), ex.getMessage());
        return buildErrorResponse("SERVICE_UNAVAILABLE", "Service temporarily unavailable. Please try again shortly.", HttpStatus.SERVICE_UNAVAILABLE, request);
    }

    @ExceptionHandler(StripeException.class)
    public ResponseEntity<ErrorResponse> handleStripeException(StripeException ex, HttpServletRequest request) {
        log.error("Stripe gateway error on {}: {}", request.getRequestURI(), ex.getMessage());
        return buildErrorResponse("PAYMENT_GATEWAY_ERROR", "Payment service is temporarily unavailable. Please try again shortly.", HttpStatus.BAD_GATEWAY, request);
    }

    private ResponseEntity<ErrorResponse> buildErrorResponse(String code, String message, HttpStatus status, HttpServletRequest request) {
        ErrorResponse response = new ErrorResponse();
        response.setErrorCode(code);
        response.setMessage(message);
        response.setErrorStatus(status);
        response.setTimeStamp(new Date());
        response.setPath(request.getRequestURI());
        return new ResponseEntity<>(response, status);
    }
}
