package com.keepsense.risk.ml;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.shared.config.AppProperties;
import com.keepsense.shared.web.RequestIdFilter;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Клиент ML-сервиса (ТЗ 6.5, NFR-ML-INT-1…5): таймауты, X-Internal-Token, X-Request-Id, батчи ≤ 200.
 *
 * <p>Клиент не бросает исключения наружу: вызывающий код (модуль risk) обязан уметь перейти на {@code RULES}.
 * Ошибки возвращаются как {@link MlUnavailable}, чтобы fallback был явным, а не «молчаливым null».
 */
@Component
public class MlScoringClient {

    private static final Logger log = LoggerFactory.getLogger(MlScoringClient.class);
    private static final int FEATURE_SCHEMA_VERSION = 1;

    private final AppProperties properties;
    private RestClient restClient;

    public MlScoringClient(AppProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void init() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getMl().getTimeoutConnect());
        factory.setReadTimeout(properties.getMl().getTimeoutRead());
        this.restClient = RestClient.builder()
                .baseUrl(properties.getMl().getBaseUrl())
                .requestFactory(factory)
                .build();
        log.info("ML-клиент настроен на {}", properties.getMl().getBaseUrl());
    }

    /** Недоступность ML: обрабатывается fallback-расчётом (FR-RSK-8). */
    public static class MlUnavailable extends RuntimeException {
        private final String reason;

        public MlUnavailable(String reason, Throwable cause) {
            super("ML-сервис недоступен: " + reason, cause);
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }

    /** Оценка батча (≤ 200 сотрудников). При ошибке — {@link MlUnavailable}. */
    public MlScoreContracts.ScoreResponse score(String algorithm, List<MlScoreContracts.ScoreItem> items) {
        if (items.isEmpty()) {
            return new MlScoreContracts.ScoreResponse(
                    new MlScoreContracts.ModelInfo(algorithm, null, null, false), List.of());
        }
        int batchSize = Math.max(1, properties.getMl().getBatchSize());
        if (items.size() > batchSize) {
            throw new IllegalArgumentException("Батч больше допустимого: " + items.size() + " > " + batchSize);
        }
        MlScoreContracts.ScoreRequest request =
                new MlScoreContracts.ScoreRequest(FEATURE_SCHEMA_VERSION, algorithm, items);
        try {
            MlScoreContracts.ScoreResponse response = restClient
                    .post()
                    .uri("/v1/score")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Internal-Token", properties.getMl().getToken())
                    .header("X-Request-Id", RequestIdFilter.currentRequestId())
                    .body(request)
                    .retrieve()
                    .body(MlScoreContracts.ScoreResponse.class);
            if (response == null || response.results() == null) {
                throw new MlUnavailable("пустой ответ", null);
            }
            return response;
        } catch (MlUnavailable e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("ML недоступен: {}", e.getMessage());
            throw new MlUnavailable(e.getClass().getSimpleName(), e);
        }
    }

    /** Паспорта моделей для экрана «Модель» (FR-RSK-3, BR-RISK-6). */
    public List<MlScoreContracts.ModelCard> models() {
        try {
            JsonNode node = restClient
                    .get()
                    .uri("/v1/models")
                    .header("X-Internal-Token", properties.getMl().getToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);
            List<MlScoreContracts.ModelCard> cards = new ArrayList<>();
            if (node != null && node.isArray()) {
                for (JsonNode item : node) {
                    Map<String, Double> metrics = new LinkedHashMap<>();
                    item.path("metrics").fields().forEachRemaining(entry -> {
                        if (entry.getValue().isNumber()) {
                            metrics.put(entry.getKey(), entry.getValue().asDouble());
                        }
                    });
                    Map<String, Double> baselines = new LinkedHashMap<>();
                    item.path("baselines").fields().forEachRemaining(entry -> {
                        if (entry.getValue().isNumber()) {
                            baselines.put(entry.getKey(), entry.getValue().asDouble());
                        }
                    });
                    cards.add(new MlScoreContracts.ModelCard(
                            item.path("algorithm").asText(),
                            item.path("version").asText(),
                            item.path("trained_at").asText(),
                            item.path("data_origin").asText(),
                            item.path("feature_schema_version").asInt(FEATURE_SCHEMA_VERSION),
                            item.path("calibrated").asBoolean(false),
                            metrics,
                            item.path("n_train").asInt(0),
                            item.path("n_test").asInt(0),
                            item.path("positive_rate").asDouble(0),
                            baselines,
                            item.path("description_ru").asText("")));
                }
            }
            return cards;
        } catch (RuntimeException e) {
            throw new MlUnavailable("models", e);
        }
    }

    public boolean isHealthy() {
        try {
            restClient.get().uri("/v1/health").retrieve().toBodilessEntity();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Для тестов и профиля «ML недоступен». */
    public void overrideBaseUrl(String baseUrl) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

}
