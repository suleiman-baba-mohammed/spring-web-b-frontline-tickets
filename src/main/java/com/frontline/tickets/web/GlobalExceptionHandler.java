package com.frontline.tickets.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.frontline.tickets.exception.ConflictException;
import com.frontline.tickets.exception.ErrorCode;
import com.frontline.tickets.exception.InvalidFieldException;
import com.frontline.tickets.exception.NotFoundException;
import com.frontline.tickets.exception.SoldOutException;
import com.frontline.tickets.exception.UnprocessableRequestException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    // code and remaining are left out of the JSON when null, so the existing 400 and 404 bodies are unchanged.
    public record ApiError(Instant timestamp, int status, String error, String message, Map<String, String> fields,
                           @JsonInclude(JsonInclude.Include.NON_NULL) ErrorCode code,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Integer remaining) {}

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> notFound(NotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalid(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(f -> fields.put(f.getField(), f.getDefaultMessage()));
        return build(HttpStatus.BAD_REQUEST, "Invalid request", fields);
    }

    @ExceptionHandler(InvalidFieldException.class)
    public ResponseEntity<ApiError> invalidField(InvalidFieldException ex) {
        return build(HttpStatus.BAD_REQUEST, "Invalid request", Map.of(ex.getField(), ex.getProblem()));
    }

    @ExceptionHandler(UnprocessableRequestException.class)
    public ResponseEntity<ApiError> unprocessable(UnprocessableRequestException ex) {
        return build(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage(), ex.getFields(), ex.getCode(), null);
    }

    @ExceptionHandler(SoldOutException.class)
    public ResponseEntity<ApiError> soldOut(SoldOutException ex) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), Map.of(), ex.getCode(), ex.getRemaining());
    }

    // SoldOutException has its own handler above, because it also reports what is left.
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiError> conflict(ConflictException ex) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), Map.of(), ex.getCode(), null);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message, Map<String, String> fields) {
        return build(status, message, fields, null, null);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message, Map<String, String> fields,
                                           ErrorCode code, Integer remaining) {
        return ResponseEntity.status(status).body(new ApiError(Instant.now(), status.value(),
                status.getReasonPhrase(), message, fields, code, remaining));
    }
}
