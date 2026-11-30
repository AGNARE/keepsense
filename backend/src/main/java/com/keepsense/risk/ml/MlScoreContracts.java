package com.keepsense.risk.ml;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/** Контракт ML-сервиса (ТЗ 9.4): запрос скоринга и ответ с объяснением. Поля — snake_case, как в ML API. */
public final class MlScoreContracts {

    private MlScoreContracts() {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScoreItem(String ref, Map<String, Double> features) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScoreRequest(
            @JsonProperty("feature_schema_version") int featureSchemaVersion,
            String algorithm,
            List<ScoreItem> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ModelInfo(
            String algorithm,
            String version,
            @JsonProperty("data_origin") String dataOrigin,
            boolean calibrated) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Factor(
            String feature,
            double value,
            double baseline,
            @JsonProperty("contribution_pp") double contributionPp,
            String direction) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScoreResult(String ref, double probability, List<Factor> factors) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ScoreResponse(ModelInfo model, List<ScoreResult> results) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ModelCard(
            String algorithm,
            String version,
            @JsonProperty("trained_at") String trainedAt,
            @JsonProperty("data_origin") String dataOrigin,
            @JsonProperty("feature_schema_version") int featureSchemaVersion,
            boolean calibrated,
            Map<String, Double> metrics,
            @JsonProperty("n_train") int nTrain,
            @JsonProperty("n_test") int nTest,
            @JsonProperty("positive_rate") double positiveRate,
            Map<String, Double> baselines,
            @JsonProperty("description_ru") String descriptionRu) {}
}
