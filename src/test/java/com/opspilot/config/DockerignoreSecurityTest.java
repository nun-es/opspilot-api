package com.opspilot.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DockerignoreSecurityTest {

    @Test
    void shouldExcludeLocalSecretsAndPreserveEnvironmentExample() throws IOException {
        List<String> rules = Files.readAllLines(Path.of(".dockerignore"));

        assertTrue(rules.contains(".env"));
        assertTrue(rules.contains(".env.*"));
        assertTrue(rules.indexOf("!.env.example") > rules.indexOf(".env.*"));
        assertTrue(rules.contains(".aws/"));
        assertTrue(rules.contains("**/.aws/"));
        assertTrue(rules.contains("**/credentials"));
        assertTrue(rules.contains("**/login/cache/"));
        assertTrue(rules.contains("*.key"));
        assertTrue(rules.contains("*.pem"));
    }
}
