package com.lumora.adapters.in.rest;

import java.util.List;
import java.sql.SQLException;
import com.lumora.application.auth.AuthFailure;
import com.lumora.domain.finance.FinanceFailure;
import com.lumora.domain.assistant.AssistantFailure;
import com.lumora.domain.audio.AudioFailure;
import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Translates MVC failures without exposing exception messages or infrastructure details. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private final ApiProblemFactory problems;

    public ApiExceptionHandler(ApiProblemFactory problems) {
        this.problems = problems;
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return super.handleExceptionInternal(exception,
                problems.generic(status, LocaleContextHolder.getLocale()), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var locale = LocaleContextHolder.getLocale();
        var problem = problems.error(ApiError.VALIDATION_ERROR, locale);
        var details = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> problems.field(error.getField(), "validation." + error.getCode(), locale))
                .distinct().toList();
        problem.setProperty("details", details.isEmpty()
                ? List.of(problems.field("body", "validation.body", locale)) : details);
        return super.handleExceptionInternal(exception, problem, headers, status, request);
    }

    @ExceptionHandler(AuthFailure.class)
    ResponseEntity<Object> handleAuthFailure(AuthFailure exception) {
        ApiError error = switch (exception.reason()) {
            case EMAIL_ALREADY_EXISTS -> ApiError.USER_EMAIL_ALREADY_EXISTS;
            case INVALID_CREDENTIALS -> ApiError.AUTH_INVALID_CREDENTIALS;
            case UNAUTHENTICATED -> ApiError.AUTH_UNAUTHENTICATED;
            case INVALID_PASSWORD -> ApiError.VALIDATION_ERROR;
        };
        var locale = LocaleContextHolder.getLocale();
        var problem = problems.error(error, locale);
        if (exception.reason() == AuthFailure.Reason.INVALID_PASSWORD) {
            problem.setProperty("details", List.of(problems.field("password", "validation.ValidPassword", locale)));
        }
        LOG.warn("Authentication request rejected [code={}]", error.name());
        var response = ResponseEntity.status(error.status());
        if (error.status() == HttpStatus.UNAUTHORIZED) response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return response.body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(org.springframework.web.multipart.MaxUploadSizeExceededException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleAudioFailure(new AudioFailure(AudioFailure.Reason.TOO_LARGE));
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestPart(org.springframework.web.multipart.support.MissingServletRequestPartException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleAudioFailure(new AudioFailure(AudioFailure.Reason.INVALID));
    }

    @ExceptionHandler(org.springframework.web.multipart.MultipartException.class)
    ResponseEntity<Object> handleMalformedMultipart(org.springframework.web.multipart.MultipartException exception) {
        return handleAudioFailure(new AudioFailure(AudioFailure.Reason.INVALID));
    }

    @ExceptionHandler(AudioFailure.class)
    ResponseEntity<Object> handleAudioFailure(AudioFailure exception) {
        ApiError error = switch (exception.reason()) {
            case TOO_LARGE -> ApiError.ASSISTANT_AUDIO_TOO_LARGE;
            case UNSUPPORTED -> ApiError.ASSISTANT_AUDIO_UNSUPPORTED;
            case SPEECH_NOT_FOUND -> ApiError.ASSISTANT_SPEECH_NOT_FOUND;
            case INVALID -> ApiError.VALIDATION_ERROR;
        };
        var locale = LocaleContextHolder.getLocale(); var problem = problems.error(error, locale);
        if (exception.reason() == AudioFailure.Reason.INVALID) {
            problem.setProperty("details", List.of(problems.field("audio", "audio.invalid", locale)));
        }
        LOG.warn("Assistant audio request rejected [code={}]", error.name());
        return ResponseEntity.status(error.status()).body(problem);
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, TransientDataAccessException.class,
            CannotCreateTransactionException.class})
    ResponseEntity<Object> handleDatabaseUnavailable(Exception exception, HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean financial = path.startsWith("/api/wallets") || path.startsWith("/api/categories") || path.startsWith("/api/transactions");
        ApiError error = path.startsWith("/api/assistant/") ? ApiError.ASSISTANT_DATABASE_UNAVAILABLE
                : financial ? ApiError.FINANCE_DATABASE_UNAVAILABLE : ApiError.AUTH_DATABASE_UNAVAILABLE;
        LOG.error("Database dependency unavailable [code={}, exceptionType={}]", error.name(), exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(problems.error(error, LocaleContextHolder.getLocale()));
    }

    @ExceptionHandler(JpaSystemException.class)
    ResponseEntity<Object> handleJpaFailure(JpaSystemException exception, HttpServletRequest request, WebRequest webRequest) {
        if (hasConnectionFailure(exception)) return handleDatabaseUnavailable(exception, request);
        return handleUnexpectedException(exception, webRequest);
    }

    private static boolean hasConnectionFailure(Throwable exception) {
        // Hibernate can wrap a terminated established connection as GenericJDBCException.
        // Inspect typed SQL states, never message text; bound traversal even for cyclic causes.
        Throwable cause = exception;
        for (int depth = 0; cause != null && depth < 32; depth++, cause = cause.getCause()) {
            // A failed Hibernate rollback may replace the original driver exception:
            // Hikari reports its already-closed connection as SQLException with no state.
            if (cause instanceof org.hibernate.TransactionException && cause.getCause() instanceof SQLException sql
                    && (sql.getSQLState() == null || sql.getSQLState().isEmpty())) return true;
            if (cause instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state != null && (state.length() == 5 && state.startsWith("08")
                        || state.equals("57P01") || state.equals("57P02") || state.equals("57P03"))) return true;
            }
        }
        return false;
    }

    @ExceptionHandler(FinanceFailure.class)
    ResponseEntity<Object> handleFinanceFailure(FinanceFailure exception) {
        ApiError error = switch (exception.reason()) {
            case WALLET_NOT_FOUND -> ApiError.WALLET_NOT_FOUND;
            case CATEGORY_NOT_FOUND -> ApiError.CATEGORY_NOT_FOUND;
            case TRANSACTION_NOT_FOUND -> ApiError.TRANSACTION_NOT_FOUND;
            case INSUFFICIENT_FUNDS -> ApiError.WALLET_INSUFFICIENT_FUNDS;
            case BALANCE_LIMIT -> ApiError.WALLET_BALANCE_LIMIT_EXCEEDED;
            case IDEMPOTENCY_CONFLICT -> ApiError.TX_IDEMPOTENCY_CONFLICT;
            case INVALID_INPUT -> ApiError.VALIDATION_ERROR;
        };
        var locale = LocaleContextHolder.getLocale();
        var problem = problems.error(error, locale);
        if (exception.reason() == FinanceFailure.Reason.INVALID_INPUT) {
            problem.setProperty("details", List.of(problems.field(exception.field(),
                    "finance.validation." + exception.rule().name().toLowerCase(java.util.Locale.ROOT), locale)));
        }
        LOG.warn("Financial request rejected [code={}]", error.name());
        return ResponseEntity.status(error.status()).body(problem);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpectedException(Exception exception, WebRequest request) {
        // Do not log exception messages: provider/SQL messages may contain sensitive data.
        LOG.error("Unhandled request failure [exceptionType={}]", exception.getClass().getSimpleName());
        return handleExceptionInternal(exception, null, new HttpHeaders(),
                HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    @ExceptionHandler(AssistantFailure.class)
    ResponseEntity<Object> handleAssistantFailure(AssistantFailure exception) {
        ApiError error = switch (exception.reason()) {
            case NOT_FOUND -> ApiError.ASSISTANT_COMMAND_NOT_FOUND;
            case EXPIRED -> ApiError.ASSISTANT_COMMAND_EXPIRED;
            case NOT_CONFIRMABLE -> ApiError.ASSISTANT_COMMAND_NOT_CONFIRMABLE;
            case PROVIDER_UNAVAILABLE -> ApiError.ASSISTANT_PROVIDER_UNAVAILABLE;
            case INVALID_RESPONSE -> ApiError.ASSISTANT_INVALID_RESPONSE;
            case RATE_LIMITED -> ApiError.ASSISTANT_RATE_LIMITED;
            case INVALID_INPUT -> ApiError.VALIDATION_ERROR;
        };
        var locale = LocaleContextHolder.getLocale();
        var problem = problems.error(error, locale);
        if (exception.reason() == AssistantFailure.Reason.INVALID_INPUT) {
            problem.setProperty("details", List.of(problems.field(exception.field(), "assistant.validation." + exception.rule(), locale)));
        }
        LOG.warn("Assistant request rejected [code={}]", error.name());
        var response = ResponseEntity.status(error.status());
        if (exception.reason() == AssistantFailure.Reason.RATE_LIMITED) response.header("Retry-After", Long.toString(exception.retryAfter()));
        return response.body(problem);
    }

}
