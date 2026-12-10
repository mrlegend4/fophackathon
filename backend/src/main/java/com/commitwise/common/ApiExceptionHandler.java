package com.commitwise.common;

import com.commitwise.detection.gemini.GeminiException;
import com.commitwise.detection.gemini.GeminiNotConfiguredException;
import com.commitwise.bank.AccountInUseException;
import com.commitwise.bank.DuplicateBankAccountException;
import com.commitwise.bank.InvalidBankAccountException;
import com.commitwise.exception.CommitmentNotFoundException;
import com.commitwise.exception.CommitmentStateException;
import com.commitwise.exception.FileStorageException;
import com.commitwise.exception.InvalidPurchaseException;
import com.commitwise.exception.InvalidTransactionException;
import com.commitwise.exception.InvalidCommitmentException;
import com.commitwise.exception.InvalidSettingException;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.user.InvalidUserException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(GeminiNotConfiguredException.class)
    public ResponseEntity<ErrorDto> handleNotConfigured(GeminiNotConfiguredException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorDto("GEMINI_NOT_CONFIGURED", e.getMessage()));
    }

    @ExceptionHandler(GeminiException.class)
    public ResponseEntity<ErrorDto> handleGemini(GeminiException e) {
        log.error("Gemini integration failure: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ErrorDto("AI_SERVICE_UNAVAILABLE",
                        "Gemini commitment detection failed. "
                        + "No results were saved. Please retry shortly."));
    }

    @ExceptionHandler(CommitmentNotFoundException.class)
    public ResponseEntity<ErrorDto> handleNotFound(CommitmentNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorDto("NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(CommitmentStateException.class)
    public ResponseEntity<ErrorDto> handleStateConflict(CommitmentStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorDto("STATE_CONFLICT", e.getMessage()));
    }

    @ExceptionHandler(DuplicateBankAccountException.class)
    public ResponseEntity<ErrorDto> handleDuplicateAccount(DuplicateBankAccountException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorDto("DUPLICATE_ACCOUNT", e.getMessage()));
    }

    @ExceptionHandler(AccountInUseException.class)
    public ResponseEntity<ErrorDto> handleAccountInUse(AccountInUseException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorDto("ACCOUNT_IN_USE", e.getMessage()));
    }

    @ExceptionHandler({InvalidTransactionException.class, InvalidCommitmentException.class,
            InvalidBankAccountException.class, InvalidUserException.class,
            InvalidSettingException.class, InvalidPurchaseException.class})
    public ResponseEntity<ErrorDto> handleInvalidInput(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorDto("INVALID_DATA", e.getMessage()));
    }

    /**
     * Safe to Spend configuration errors: the user's financial setup is
     * incomplete or stale (missing buffer, no connected accounts, no
     * eligible salary, stale commitment schedule). The machine-readable
     * reason becomes the error code; the message names what needs
     * attention.
     */
    @ExceptionHandler(SafeToSpendConfigurationException.class)
    public ResponseEntity<ErrorDto> handleSafeToSpendConfiguration(
            SafeToSpendConfigurationException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(new ErrorDto(e.getReason().name(), e.getMessage()));
    }

    @ExceptionHandler(FileStorageException.class)
    public ResponseEntity<ErrorDto> handleFileStorage(FileStorageException e) {
        log.error("Persistence failure: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorDto("STORAGE_ERROR",
                        "Data could not be saved. Please retry shortly."));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorDto> handleResponseStatus(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(new ErrorDto(e.getStatusCode().toString(),
                        e.getReason() == null ? "Request failed" : e.getReason()));
    }

    @ExceptionHandler(com.commitwise.exception.AdminNotAuthorizedException.class)
    public ResponseEntity<ErrorDto> handleAdminNotAuthorized(
            com.commitwise.exception.AdminNotAuthorizedException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorDto("ADMIN_NOT_AUTHORIZED", e.getMessage()));
    }

    @ExceptionHandler(com.commitwise.exception.AdminKeyNotConfiguredException.class)
    public ResponseEntity<ErrorDto> handleAdminKeyNotConfigured(
            com.commitwise.exception.AdminKeyNotConfiguredException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ErrorDto("ADMIN_NOT_CONFIGURED", e.getMessage()));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorDto> handleMethodNotSupported(
            org.springframework.web.HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(new ErrorDto("METHOD_NOT_ALLOWED", e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorDto> handleUnexpected(Exception e) {
        log.error("Unexpected server error: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorDto("INTERNAL_ERROR", "An unexpected error occurred."));
    }

    /** Matches the previous Map.of("error", ..., "message", ...) shape. */
    public record ErrorDto(String error, String message) {
    }
}
