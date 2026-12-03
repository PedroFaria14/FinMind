package com.lumora;

import org.testcontainers.utility.DockerImageName;
import org.testcontainers.images.builder.ImageFromDockerfile;
import java.nio.file.*;

/** Matches the patched PostgreSQL 17 image in both Compose configurations. */
final class TestImages {
    static final DockerImageName POSTGRES = DockerImageName.parse(new ImageFromDockerfile()
            .withDockerfile(dockerfile()).get()).asCompatibleSubstituteFor("postgres");
    private static Path dockerfile() {
        Path directory = Path.of("").toAbsolutePath();
        while (directory != null) {
            Path file = directory.resolve("docker/postgres/Dockerfile");
            if (Files.isRegularFile(file)) return file;
            directory = directory.getParent();
        }
        throw new IllegalStateException("The project's hardened PostgreSQL Dockerfile is required");
    }
    private TestImages() {}
}
