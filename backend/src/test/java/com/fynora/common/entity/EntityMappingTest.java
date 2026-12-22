package com.fynora.common.entity;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Tüm entity eşlemelerinin, gerçek veritabanı bağlantısı olmadan doğrulanmasını sağlar:
 * JPA standart şema üretimi ile tüm varlıklardan PostgreSQL DDL script'i üretilir
 * ({@code target/schema-ddl-preview.sql}). Geçersiz bir eşleme varsa EntityManagerFactory
 * oluşturulurken hata fırlar.
 */
class EntityMappingTest {

    @Test
    void allEntityMappings_generateValidPostgresDdl() throws Exception {
        String outputFile = "target" + File.separator + "schema-ddl-preview.sql";

        Map<String, String> props = new HashMap<>();
        props.put("jakarta.persistence.schema-generation.scripts.action", "create");
        props.put("jakarta.persistence.schema-generation.scripts.create-target", outputFile);

        EntityManagerFactory emf = Persistence.createEntityManagerFactory("fynora-mapping-test", props);
        try {
            assertThat(emf.isOpen()).isTrue();
        } finally {
            emf.close();
        }

        File ddl = new File(outputFile);
        assertThat(ddl).exists();
        String script = Files.readString(ddl.toPath(), StandardCharsets.UTF_8);

        // Tüm tablolar üretilmiş olmalı
        assertThat(script).contains("create table users");
        assertThat(script).contains("create table institutions");
        assertThat(script).contains("create table institution_memberships");
        assertThat(script).contains("create table categories");
        assertThat(script).contains("create table item_reports");
        assertThat(script).contains("create table report_photos");
        assertThat(script).contains("create table item_private_details");
        assertThat(script).contains("create table match_suggestions");
        assertThat(script).contains("create table ownership_claims");
        assertThat(script).contains("create table claim_evidences");
        assertThat(script).contains("create table handovers");
        assertThat(script).contains("create table notifications");

        // Önemli benzersizlik kısıtları da DDL'e yansımalı
        assertThat(script).contains("uk_users_email");
        assertThat(script).contains("uk_institutions_code");
        assertThat(script).contains("uk_memberships_user_institution");
        assertThat(script).contains("uk_categories_name");
        assertThat(script).contains("uk_matches_lost_found");
        assertThat(script).contains("uk_claims_claimant_report");

        // camelCase alanlar snake_case kolonlara dönüşmeli (Spring Boot üretim davranışı ile aynı)
        assertThat(script).contains("created_at");
        assertThat(script).contains("updated_at");
        assertThat(script).contains("similarity_score numeric(5,4)");
        assertThat(script).contains("password_hash");
        assertThat(script).contains("global_role");
    }
}
