package com.lumora.adapters.in.rest.auth;

import java.util.Locale;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CredentialsRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @ValidPassword String password) {
    public CredentialsRequest {
        if (email != null) email = email.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return "CredentialsRequest[redacted]";
    }
}
