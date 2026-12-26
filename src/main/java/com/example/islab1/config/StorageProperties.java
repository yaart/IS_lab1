package com.example.islab1.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.storage")
public class StorageProperties {

    private String spoolDir = "spool";

    private final Minio minio = new Minio();

    @Getter
    @Setter
    public static class Minio {

        private boolean enabled = false;
        private String endpoint = "http://localhost:9000";
        private String accessKey = "minioadmin";
        private String secretKey = "minioadmin";
        private String bucket = "imports";
    }
}
