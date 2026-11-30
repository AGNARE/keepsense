package com.keepsense.shared.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Кеши: состав команды и настройки организации с коротким TTL (раздел 3.3, п. 6). */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String TEAM_IDS = "teamIds";
    public static final String ORGANIZATION_SETTINGS = "organizationSettings";

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager(TEAM_IDS, ORGANIZATION_SETTINGS);
        manager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(Duration.ofMinutes(10))
                .recordStats());
        return manager;
    }
}
