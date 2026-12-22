package com.fynora.notification.config;

import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Bildirim tekilleştirmesinin dayandığı kısmi unique index'i ({@code uk_notifications_event}) garanti eder.
 *
 * <p>Hibernate kısmi (WHERE koşullu) index üretemediği için sıfırdan kurulan veritabanında bu index
 * oluşmuyor ve {@code ON CONFLICT DO NOTHING} etkisiz kalıyordu. İşlem idempotenttir, veri silmez;
 * tabloda önceden mükerrer kayıt varsa index oluşturulmaz ve hata loglanır.</p>
 */
@Component
public class NotificationIndexInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(NotificationIndexInitializer.class);

    static final String CREATE_INDEX_SQL = """
            CREATE UNIQUE INDEX IF NOT EXISTS uk_notifications_event
                ON notifications (recipient_id, type, reference_type, reference_id)
                WHERE reference_type IS NOT NULL AND reference_id IS NOT NULL
            """;

    private final JdbcTemplate jdbcTemplate;

    public NotificationIndexInitializer(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            jdbcTemplate.execute(CREATE_INDEX_SQL);
        } catch (DataAccessException e) {
            log.error("uk_notifications_event index'i oluşturulamadı; bildirimler mükerrer yazılabilir. "
                    + "Mevcut mükerrer kayıtları kontrol edin.", e);
        }
    }
}
