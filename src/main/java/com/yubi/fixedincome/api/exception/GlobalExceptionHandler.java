package com.yubi.fixedincome.api.exception;

import com.yubi.fixedincome.analytics.yield.YieldConvergenceException;
import com.yubi.fixedincome.application.dto.ErrorResponse;
import com.yubi.fixedincome.domain.bond.InvalidBondException;
import com.yubi.fixedincome.domain.market.MarketDataException;
import com.yubi.fixedincome.domain.market.StaleMarketDataException;
import com.yubi.fixedincome.domain.pricing.InvalidYieldException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleBeanValidation(MethodArgumentNotValidException ex,
                                                              HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError err : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(err.getField(), err.getDefaultMessage());
        }
        return build(HttpStatus.BAD_REQUEST, "Validation Failed",
                "One or more request fields failed validation", request.getRequestURI(), fieldErrors);
    }

    @ExceptionHandler({InvalidBondException.class, InvalidYieldException.class, IllegalArgumentException.class})
    public ResponseEntity<ErrorResponse> handleDomainValidation(RuntimeException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "Invalid Domain Input", ex.getMessage(), request.getRequestURI(), null);
    }

    @ExceptionHandler(StaleMarketDataException.class)
    public ResponseEntity<ErrorResponse> handleStaleMarketData(StaleMarketDataException ex,
                                                               HttpServletRequest request) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "Stale Market Data",
                ex.getMessage(), request.getRequestURI(), null);
    }

    @ExceptionHandler(MarketDataException.class)
    public ResponseEntity<ErrorResponse> handleMarketData(MarketDataException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "Market Data Error", ex.getMessage(), request.getRequestURI(), null);
    }

    @ExceptionHandler(YieldConvergenceException.class)
    public ResponseEntity<ErrorResponse> handleYieldConvergence(YieldConvergenceException ex,
                                                                HttpServletRequest request) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "Yield Solver Convergence Failure",
                ex.getMessage(), request.getRequestURI(), null);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleMalformedJson(HttpMessageNotReadableException ex,
                                                             HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "Malformed Request Payload",
                "Invalid JSON or unsupported enum/date format", request.getRequestURI(), null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception at path={}", request.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                "An unexpected error occurred", request.getRequestURI(), null);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String error, String message,
                                                String path, Map<String, String> validationErrors) {
        ErrorResponse body = new ErrorResponse(
                Instant.now(),
                status.value(),
                error,
                message,
                path,
                validationErrors
        );
        return ResponseEntity.status(status).body(body);
    }
}
