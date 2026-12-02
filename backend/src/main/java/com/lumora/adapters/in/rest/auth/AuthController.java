package com.lumora.adapters.in.rest.auth;

import java.util.UUID;
import com.lumora.application.auth.AuthService;
import com.lumora.application.auth.UserProfile;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController {
    private static final Logger LOG = LoggerFactory.getLogger(AuthController.class);
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/api/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    UserProfile register(@Valid @RequestBody CredentialsRequest request) {
        var profile = auth.register(request.email(), request.password());
        LOG.info("User registration completed");
        return profile;
    }

    @PostMapping("/api/auth/login")
    AuthService.LoginResult login(@Valid @RequestBody CredentialsRequest request) {
        var result = auth.login(request.email(), request.password());
        LOG.info("User authentication completed");
        return result;
    }

    @GetMapping("/api/users/me")
    UserProfile currentUser(@AuthenticationPrincipal Jwt jwt) {
        return auth.currentUser(UUID.fromString(jwt.getSubject()));
    }
}
