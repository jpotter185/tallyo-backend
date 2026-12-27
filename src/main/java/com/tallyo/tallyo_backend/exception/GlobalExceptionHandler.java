package com.tallyo.tallyo_backend.exception;

import com.tallyo.tallyo_backend.dto.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.DateTimeException;
import java.time.Instant;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ApiError> handleInvalidRequest(
            InvalidRequestException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.badRequest().body(
                buildError("BAD_REQUEST", ex.getMessage(), null, request)
        );
    }

    // A param's converter turned its value down (LeagueConverter).
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleUnreadableParam(
            MethodArgumentTypeMismatchException ex,
            HttpServletRequest request
    ) {
        return ex.getRootCause() instanceof InvalidRequestException invalid
                ? handleInvalidRequest(invalid, request)
                : handleUnexpectedException(ex, request);
    }

    // Also how Spring reports an empty league, like "?league=".
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingParam(
            MissingServletRequestParameterException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.badRequest().body(
                buildError("BAD_REQUEST", ex.getParameterName() + " is required", null, request)
        );
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleResourceNotFound(
            ResourceNotFoundException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                buildError("NOT_FOUND", ex.getMessage(), null, request)
        );
    }

    @ExceptionHandler(DateTimeException.class)
    public ResponseEntity<ApiError> handleDateTimeException(
            DateTimeException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.badRequest().body(
                buildError("INVALID_TIMEZONE", "Invalid timezone", ex.getMessage(), request)
        );
    }

    @ExceptionHandler({ResourceAccessException.class, RestClientException.class})
    public ResponseEntity<ApiError> handleUpstreamServiceException(
            RestClientException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(
                buildError(
                        "UPSTREAM_SERVICE_UNAVAILABLE",
                        "Unable to reach upstream sports data provider",
                        extractDetails(ex),
                        request
                )
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpectedException(
            Exception ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                buildError(
                        "INTERNAL_ERROR",
                        "An unexpected error occurred",
                        extractDetails(ex),
                        request
                )
        );
    }

    private String extractDetails(Throwable throwable) {
        if (throwable == null) {
            return null;
        }

        Throwable root = throwable;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }

        String top = throwable.getMessage();
        String bottom = root.getMessage();

        if (bottom == null || bottom.isBlank() || root == throwable) {
            return top;
        }

        String rootSummary = root.getClass().getSimpleName() + ": " + bottom;
        return (top == null || top.isBlank()) ? rootSummary : top + " | root cause: " + rootSummary;
    }

    private ApiError buildError(String code, String message, String details, HttpServletRequest request) {
        return ApiError.builder()
                .code(code)
                .message(message)
                .details(details)
                .path(request.getRequestURI())
                .timestamp(Instant.now().toString())
                .build();
    }
}
