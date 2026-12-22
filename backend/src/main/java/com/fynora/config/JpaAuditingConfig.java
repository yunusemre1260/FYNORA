package com.fynora.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * {@link com.fynora.common.entity.BaseEntity} üzerindeki
 * {@code createdAt} / {@code updatedAt} alanlarının otomatik doldurulmasını sağlar.
 */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
