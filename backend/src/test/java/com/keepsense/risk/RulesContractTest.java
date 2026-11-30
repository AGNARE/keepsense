package com.keepsense.risk;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.risk.domain.RulesScorer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Контракт Java-fallback ↔ ML (NFR-ML-INT-2, NFR-TEST-4): одни и те же векторы считаются обеими сторонами.
 * Файл генерируется ML-сервисом (`ml/scripts/generate_test_vectors.py`).
 */
class RulesContractTest {

    private static JsonNode document;

    @BeforeAll
    static void load() throws IOException {
        Path path = Path.of("..", "docs", "ml-contract", "test-vectors.json");
        if (!Files.exists(path)) {
            path = Path.of("docs", "ml-contract", "test-vectors.json");
        }
        assertThat(path).as("файл общих тест-векторов должен существовать").exists();
        document = new ObjectMapper().readTree(Files.readString(path));
    }

    @Test
    void weightsMatchContract() {
        JsonNode weights = document.path("rules_weights");
        assertThat(RulesScorer.WEIGHTS).hasSize(7);
        assertThat(RulesScorer.WEIGHTS.values().stream().mapToDouble(Double::doubleValue).sum()).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-9));
        RulesScorer.WEIGHTS.forEach((feature, weight) -> assertThat(weight)
                .as("вес %s", feature)
                .isCloseTo(weights.path(feature).asDouble(), org.assertj.core.data.Offset.offset(1e-12)));
    }

    @Test
    void baselinesMatchContract() {
        JsonNode baselines = document.path("baselines");
        RulesScorer.BASELINES.forEach((feature, value) -> assertThat(value)
                .as("медиана %s", feature)
                .isCloseTo(baselines.path(feature).asDouble(), org.assertj.core.data.Offset.offset(1e-9)));
    }

    @Test
    void everyVectorMatchesProbabilityAndContributions() {
        double tolerance = document.path("tolerance").asDouble(1e-6);
        JsonNode vectors = document.path("vectors");
        assertThat(vectors).isNotNull();
        assertThat(vectors.size()).isGreaterThanOrEqualTo(20);

        int checked = 0;
        for (JsonNode vector : vectors) {
            String id = vector.path("id").asText();
            Map<String, Double> features = features(vector.path("features"));
            double expected = vector.path("expected_probability").asDouble();
            assertThat(RulesScorer.probability(features))
                    .as("вероятность вектора %s", id)
                    .isCloseTo(expected, org.assertj.core.data.Offset.offset(tolerance));

            Map<String, Double> contributions = RulesScorer.contributions(features);
            JsonNode expectedContributions = vector.path("expected_contributions");
            for (String feature : RulesScorer.FEATURES) {
                assertThat(contributions.get(feature))
                        .as("вклад %s в векторе %s", feature, id)
                        .isCloseTo(expectedContributions.path(feature).asDouble(), org.assertj.core.data.Offset.offset(tolerance));
            }
            checked++;
        }
        assertThat(checked).isEqualTo(vectors.size());
    }

    @Test
    void directionIsUpForPositiveContribution() {
        assertThat(RulesScorer.direction(1.5)).isEqualTo("UP");
        assertThat(RulesScorer.direction(-1.5)).isEqualTo("DOWN");
        assertThat(RulesScorer.direction(0.0)).isEqualTo("DOWN");
    }

    private Map<String, Double> features(JsonNode node) {
        Map<String, Double> features = new LinkedHashMap<>();
        RulesScorer.FEATURES.forEach(feature -> features.put(feature, node.path(feature).asDouble()));
        return features;
    }
}
