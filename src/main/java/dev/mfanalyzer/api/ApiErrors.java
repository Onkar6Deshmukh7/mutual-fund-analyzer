package dev.mfanalyzer.api;

import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<?> invalid(IllegalArgumentException e) { return ResponseEntity.badRequest().body(Map.of("message", e.getMessage() == null ? "Invalid input" : e.getMessage())); }
    @ExceptionHandler(InvalidPasswordException.class)
    ResponseEntity<?> password() { return ResponseEntity.badRequest().body(Map.of("message", "The PDF password is incorrect")); }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<?> validation() { return ResponseEntity.badRequest().body(Map.of("message", "Enter a valid email and a password between 12 and 64 characters")); }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> status(ResponseStatusException e) { return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", e.getReason() == null ? "Request failed" : e.getReason())); }
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<?> size() { return ResponseEntity.status(413).body(Map.of("message", "Maximum PDF size is 20 MiB")); }
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception e) {
        // Log only the exception class: database/PDF exception messages can contain private input.
        org.slf4j.LoggerFactory.getLogger(ApiErrors.class).error("Request failed: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(500).body(Map.of("message", "The request could not be completed. Please retry."));
    }
}
