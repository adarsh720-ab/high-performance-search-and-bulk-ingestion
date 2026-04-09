package com.optimization;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.elasticsearch.repository.config.EnableElasticsearchRepositories;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * FIX: You must explicitly separate JPA and ES repository scan packages.
 * Without this, Spring tries to create JPA proxies for ES repositories (and vice versa),
 * causing "No identifier specified for entity" or bean creation errors at startup.
 */
@SpringBootApplication
@EnableJpaRepositories(basePackages = "com.optimization.repository.jpa")
@EnableElasticsearchRepositories(basePackages = "com.optimization.repository.es")
@EnableAsync
public class ElasticsearchOptimizationApplication {

    public static void main(String[] args) {
        SpringApplication.run(ElasticsearchOptimizationApplication.class, args);
    }
}
