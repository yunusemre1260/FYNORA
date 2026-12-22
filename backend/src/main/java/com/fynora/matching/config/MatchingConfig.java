package com.fynora.matching.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Eşleştirme yapılandırma özelliklerini etkinleştirir.
 */
@Configuration
@EnableConfigurationProperties(MatchingProperties.class)
public class MatchingConfig {
}
