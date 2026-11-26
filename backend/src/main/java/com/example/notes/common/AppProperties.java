package com.example.notes.common;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 应用配置（见 application.yml 的 app.*）。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Minio minio = new Minio();
    private Ai ai = new Ai();
    private Vector vector = new Vector();
    private Collab collab = new Collab();
    private Quotas quotas = new Quotas();

    @Getter
    @Setter
    public static class Jwt {
        private String secret;
        private int accessHours = 2;
        private int refreshDays = 7;
        private int collabTokenSeconds = 60;
    }

    @Getter
    @Setter
    public static class Minio {
        private String endpoint;
        private String accessKey;
        private String secretKey;
        private String bucketAvatars = "avatars";
        private String bucketAssets = "note-assets";
        private String bucketMaterials = "materials";
        private int presignSeconds = 300;
    }

    @Getter
    @Setter
    public static class Ai {
        private String provider = "openai-compatible";
        private String baseUrl;
        private String apiKey;
        private String chatModel;
        private String embeddingModel;
        private int timeoutSeconds = 120;
        private int maxRetries = 3;
        private String promptVersion = "v1";
        private int summaryCacheDays = 7;
    }

    @Getter
    @Setter
    public static class Vector {
        private boolean enabled = true;
        private String url;
        private String username;
        private String password;
        private int dimension = 1024;
        private int topK = 8;
    }

    @Getter
    @Setter
    public static class Collab {
        private String internalUrl;
        private String internalToken = "internal-token";
        private int snapshotIdleSeconds = 30;
        private int snapshotUpdateThreshold = 500;
        private int maxParticipants = 20;
    }

    @Getter
    @Setter
    public static class Quotas {
        private int dailySummary = 50;
        private int dailyQa = 100;
    }
}
