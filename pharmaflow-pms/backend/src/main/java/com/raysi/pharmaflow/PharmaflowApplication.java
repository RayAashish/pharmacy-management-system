package com.raysi.pharmaflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@SpringBootApplication
@EnableScheduling
public class PharmaflowApplication {

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        loadLocalDotEnv();
        SpringApplication.run(PharmaflowApplication.class, args);
    }

    private static void loadLocalDotEnv() {
        String userHome = System.getProperty("user.home", "");
        java.util.ArrayList<Path> candidates = new java.util.ArrayList<>(List.of(
                Path.of(".env"),
                Path.of("../.env"),
                Path.of("../../.env"),
                Path.of("pharmaflow-pms/.env"),
                Path.of("pharmaflow-pms/backend/.env")
        ));
        if (!userHome.isBlank()) {
            candidates.add(Path.of(userHome, "Library", "Application Support", "com.raysi.pharmaflow", ".env"));
            candidates.add(Path.of(userHome, ".pharmaflow", ".env"));
        }
        for (Path path : candidates) {
            if (!Files.isRegularFile(path)) {
                continue;
            }
            try {
                for (String rawLine : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                    String line = rawLine.trim();
                    if (line.isEmpty() || line.startsWith("#")) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String key = line.substring(0, eq).trim();
                    String val = line.substring(eq + 1).trim();
                    if ((val.startsWith("\"") && val.endsWith("\"")) || (val.startsWith("'") && val.endsWith("'"))) {
                        val = val.substring(1, val.length() - 1);
                    }
                    if (!key.isEmpty() && System.getenv(key) == null && System.getProperty(key) == null) {
                        System.setProperty(key, val);
                    }
                }
            } catch (Exception ignored) {
                // Non-fatal fallback: rely on environment variables / defaults
            }
        }
    }
}
