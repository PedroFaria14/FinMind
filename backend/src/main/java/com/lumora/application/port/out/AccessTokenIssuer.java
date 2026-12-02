package com.lumora.application.port.out;

import com.lumora.domain.user.User;

public interface AccessTokenIssuer {
    IssuedToken issue(User user);

    record IssuedToken(String value, long expiresIn) {
        @Override
        public String toString() {
            return "IssuedToken[redacted]";
        }
    }
}
