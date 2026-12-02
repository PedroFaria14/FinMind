package com.lumora;

import org.testcontainers.utility.DockerImageName;

/** Matches the patched PostgreSQL 17 image in both Compose configurations. */
final class TestImages {
    // Testcontainers 2.0.2 misparses combined tag@digest references. Keep the immutable
    // official digest and declare the verified PostgreSQL compatibility explicitly.
    static final DockerImageName POSTGRES = DockerImageName.parse(
            "postgres@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73")
            .asCompatibleSubstituteFor("postgres");
    private TestImages() {}
}
