package com.keepsense.shared.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Встроенный PostgreSQL 16 для профилей dev/test (решение D-002).
 *
 * <p>Внешний сервис БД не требуется; данные живут в каталоге временных файлов процесса. Схема создаётся Flyway.
 */
@Configuration
@Profile("embedded-db")
public class EmbeddedPostgresConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedPostgresConfig.class);
    private static final int PREFERRED_PORT = 54329;
    private static final Object LOCK = new Object();
    private static EmbeddedPostgres instance;

    @Bean(destroyMethod = "")
    public EmbeddedPostgres embeddedPostgres() {
        synchronized (LOCK) {
            if (instance == null) {
                int port = isPortFree(PREFERRED_PORT) ? PREFERRED_PORT : freePort();
                try {
                    instance = EmbeddedPostgres.builder().setPort(port).start();
                } catch (IOException | RuntimeException e) {
                    port = freePort();
                    log.warn("Порт {} занят, встроенный PostgreSQL стартует на {}", PREFERRED_PORT, port);
                    instance = start(port);
                }
                log.info("Встроенный PostgreSQL 16 запущен на порту {}", instance.getPort());
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try {
                        instance.close();
                    } catch (IOException ignored) {
                        // процесс завершается
                    }
                }));
            }
            return instance;
        }
    }

    private EmbeddedPostgres start(int port) {
        try {
            return EmbeddedPostgres.builder().setPort(port).start();
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось запустить встроенный PostgreSQL", e);
        }
    }

    private boolean isPortFree(int port) {
        try (ServerSocket socket = new ServerSocket()) {
            socket.setReuseAddress(true);
            socket.bind(new java.net.InetSocketAddress("127.0.0.1", port));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Bean
    public DataSource dataSource(EmbeddedPostgres postgres) {
        HikariConfig config = new HikariConfig();
        config.setDataSource(postgres.getPostgresDatabase());
        config.setMaximumPoolSize(12);
        config.setPoolName("keepsense-embedded");
        return new HikariDataSource(config);
    }
}
