package com.lumora.adapters.in.rest;

import java.util.List;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/** One error representation for MVC and failures raised before DispatcherServlet. */
@Component
public class ApiProblemFactory {
    private final MessageSource messages;

    public ApiProblemFactory(MessageSource messages) {
        this.messages = messages;
    }

    public ProblemDetail generic(HttpStatusCode status, Locale locale) {
        String key = status.is5xxServerError() ? "problem.server" : "problem.request";
        var problem = ProblemDetail.forStatusAndDetail(status, message(key + ".detail", locale));
        // Framework 7 no longer initializes this RFC default; keep the published contract.
        problem.setType(java.net.URI.create("about:blank"));
        problem.setTitle(message(key + ".title", locale));
        if (status.value() == 400) {
            problem.setProperty("code", ApiError.VALIDATION_ERROR.name());
            problem.setProperty("details", List.of(field("body", "validation.body", locale)));
        }
        return problem;
    }

    public ProblemDetail error(ApiError error, Locale locale) {
        var problem = generic(error.status(), locale);
        problem.setDetail(message(error.messageKey(), locale));
        problem.setProperty("code", error.name());
        return problem;
    }

    public FieldDetail field(String field, String messageKey, Locale locale) {
        return new FieldDetail(field, message(messageKey, locale));
    }

    public String message(String key, Locale locale) {
        return messages.getMessage(key, null, locale);
    }

    public record FieldDetail(String field, String message) {}
}
