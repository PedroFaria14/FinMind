package com.lumora;

import java.security.SecureRandom;
import java.util.Base64;

/** Ephemeral test-only key, regenerated in each test JVM; never a development default. */
public final class TestKeys {
    public static final String JWT_SECRET;
    static {
        byte[] bytes = new byte[64];
        new SecureRandom().nextBytes(bytes);
        JWT_SECRET = Base64.getEncoder().encodeToString(bytes);
    }
    private TestKeys() {}
}
