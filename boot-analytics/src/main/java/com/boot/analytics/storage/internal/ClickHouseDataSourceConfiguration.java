package com.boot.analytics.storage.internal;

import com.boot.analytics.shared.api.AnalyticsProperties;
import com.boot.analytics.shared.api.AnalyticsProperties.ClickHouseSpec;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * Separates the primary PostgreSQL {@link DataSource} (used by Flyway and {@code JdbcUserDetailsManager})
 * from the dedicated ClickHouse OLAP {@link DataSource} used for conversation trace ingestion and queries.
 */
@Configuration
@EnableConfigurationProperties(AnalyticsProperties.class)
class ClickHouseDataSourceConfiguration {

    @Bean
    @Primary
    @ConfigurationProperties("spring.datasource")
    DataSourceProperties primaryPostgresProperties() {
        return new DataSourceProperties();
    }

    @Bean(name = "dataSource")
    @Primary
    @ConfigurationProperties("spring.datasource.hikari")
    DataSource primaryPostgresDataSource(DataSourceProperties primaryPostgresProperties) {
        return primaryPostgresProperties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
    }

    @Bean(name = "jdbcTemplate")
    @Primary
    JdbcTemplate primaryPostgresJdbcTemplate(@Qualifier("dataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean(name = "clickHouseDataSource", destroyMethod = "close")
    DataSource clickHouseDataSource(AnalyticsProperties properties) {
        ClickHouseSpec ch = properties.clickhouse();
        HikariConfig config = new HikariConfig();
        config.setPoolName("clickhouse-analytics-pool");
        config.setDriverClassName("com.clickhouse.jdbc.ClickHouseDriver");
        config.setJdbcUrl(ch.jdbcUrl());
        config.setUsername(ch.username());
        config.setPassword(ch.password());
        config.setMaximumPoolSize(ch.maxPoolSize());
        config.setMinimumIdle(ch.minIdle());
        config.setConnectionTimeout(ch.connectionTimeoutMs());
        config.setInitializationFailTimeout(ch.initializationFailTimeoutMs());
        return new HikariDataSource(config);
    }

    @Bean(name = "clickHouseJdbcTemplate")
    JdbcTemplate clickHouseJdbcTemplate(@Qualifier("clickHouseDataSource") DataSource clickHouseDataSource) {
        return new JdbcTemplate(clickHouseDataSource);
    }
}
