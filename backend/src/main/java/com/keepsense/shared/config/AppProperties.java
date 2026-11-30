package com.keepsense.shared.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Типизированный доступ к верхнеуровневой конфигурации {@code keepsense.*} (раздел 6.7 ТЗ). */
@Getter
@Setter
@ConfigurationProperties(prefix = "keepsense")
public class AppProperties {

    private Organization organization = new Organization();
    private Security security = new Security();
    private Ml ml = new Ml();
    private Risk risk = new Risk();
    private Kpi kpi = new Kpi();
    private Reco reco = new Reco();
    private Rewards rewards = new Rewards();
    private Actions actions = new Actions();
    private Surveys surveys = new Surveys();
    private Mail mail = new Mail();
    private Demo demo = new Demo();
    private Spa spa = new Spa();

    @Getter
    @Setter
    public static class Organization {
        private boolean bootstrapEnabled = true;
    }

    @Getter
    @Setter
    public static class Security {
        private Duration sessionIdleTimeout = Duration.ofHours(8);
        private Duration sessionAbsoluteTimeout = Duration.ofHours(24);
        private int loginMaxAttempts = 5;
        private Duration loginLockDuration = Duration.ofMinutes(15);
        private int rateLimitPerMinute = 300;
        private boolean secureCookies = true;
    }

    @Getter
    @Setter
    public static class Ml {
        private String baseUrl = "http://localhost:8001";
        private String token = "dev-internal-token";
        private Duration timeoutConnect = Duration.ofSeconds(2);
        private Duration timeoutRead = Duration.ofSeconds(8);
        private int batchSize = 200;
    }

    @Getter
    @Setter
    public static class Risk {
        private String defaultAlgorithm = "LOGREG";
        private int lowThreshold = 33;
        private int highThreshold = 66;
        private int minCoverage = 4;
    }

    @Getter
    @Setter
    public static class Kpi {
        private double weightTime = 0.5;
        private double weightReopen = 0.2;
        private double weightRating = 0.3;
    }

    @Getter
    @Setter
    public static class Reco {
        private int kpiHigh = 75;
        private int kpiMid = 50;
    }

    @Getter
    @Setter
    public static class Rewards {
        private double levelSPct = 5;
        private double levelMPct = 10;
        private double levelLPct = 15;
        private double maxBonusPct = 30;
        private double retentionMultiplier = 1.0;
        private long hrApprovalLimit = 20000;
    }

    @Getter
    @Setter
    public static class Actions {
        private int slaReminderHours = 48;
        private int slaEscalationBusinessDays = 5;
    }

    @Getter
    @Setter
    public static class Surveys {
        private int minGroupSize = 5;
    }

    @Getter
    @Setter
    public static class Mail {
        private boolean enabled = false;
        private String from = "no-reply@keepsense.local";
    }

    @Getter
    @Setter
    public static class Demo {
        private boolean enabled = false;
    }

    @Getter
    @Setter
    public static class Spa {
        private String basePath = "/app";
    }
}
