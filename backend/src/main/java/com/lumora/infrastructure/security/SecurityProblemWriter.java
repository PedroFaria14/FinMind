package com.lumora.infrastructure.security;

import java.io.IOException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumora.adapters.in.rest.ApiError;
import com.lumora.adapters.in.rest.ApiProblemFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class SecurityProblemWriter {
    private final ApiProblemFactory problems;
    private final ObjectMapper mapper;
    private final LocaleResolver locales;

    public SecurityProblemWriter(ApiProblemFactory problems, ObjectMapper mapper, LocaleResolver locales) {
        this.problems = problems;
        this.mapper = mapper;
        this.locales = locales;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ApiError error) throws IOException {
        var problem = problems.error(error, locales.resolveLocale(request));
        problem.setInstance(UriComponentsBuilder.fromPath(request.getRequestURI()).build().encode().toUri());
        response.setStatus(error.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        mapper.writeValue(response.getOutputStream(), problem);
    }
}
