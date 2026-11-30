package com.keepsense.signals.config;

import com.keepsense.signals.service.port.OneOnOneStatsPort;
import com.keepsense.signals.service.port.SatisfactionPort;
import java.util.OptionalDouble;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Реализации портов сигналов по умолчанию: модули {@code surveys} и {@code oneonone} ещё не существуют,
 * поэтому признаки 5 и 6 ТЗ 5.1 возвращают значения по умолчанию и помечаются «не по факту».
 *
 * <p>Как только появится настоящий модуль, он объявит свой бин, и этот не будет создан
 * ({@link ConditionalOnMissingBean}).
 */
@Configuration
public class SignalPortsConfig {

    @Bean
    @ConditionalOnMissingBean(SatisfactionPort.class)
    public SatisfactionPort defaultSatisfactionPort() {
        return (organizationId, employeeId, from, to) -> OptionalDouble.empty();
    }

    @Bean
    @ConditionalOnMissingBean(OneOnOneStatsPort.class)
    public OneOnOneStatsPort defaultOneOnOneStatsPort() {
        return (organizationId, employeeId, from, to) -> new OneOnOneStatsPort.Stats(0, 0);
    }
}
