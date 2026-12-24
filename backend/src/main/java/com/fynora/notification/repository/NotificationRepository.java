package com.fynora.notification.repository;

import com.fynora.notification.entity.Notification;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Bildirim varlıkları için veri erişim arayüzü.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByRecipientId(Long recipientId);

    List<Notification> findByRecipientIdAndIsReadFalse(Long recipientId);

    Page<Notification> findByRecipientId(Long recipientId, Pageable pageable);

    long countByRecipientIdAndIsReadFalse(Long recipientId);

    /**
     * Aynı olay için aynı alıcıya bildirimi DB seviyesinde tekilleştirir. PostgreSQL'in kısmi unique
     * index'i ({@code uk_notifications_event}) üzerinde {@code ON CONFLICT DO NOTHING} kullanır:
     * eşzamanlı iki transaction aynı anahtarı yazmaya çalışırsa ikincisi hata almadan 0 satır etkiler,
     * böylece ana iş transaction'ı rollback olmaz.
     *
     * @return eklenen satır sayısı (0 veya 1)
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO notifications
                (recipient_id, type, title, content, is_read, reference_type, reference_id, created_at, updated_at)
            VALUES
                (:recipientId, :type, :title, :content, false, :referenceType, :referenceId, now(), now())
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("recipientId") Long recipientId,
                       @Param("type") String type,
                       @Param("title") String title,
                       @Param("content") String content,
                       @Param("referenceType") String referenceType,
                       @Param("referenceId") Long referenceId);

    /**
     * Aynı kayda ait önceki bildirimi son durumla değiştirir ve yeniden okunmamış yapar.
     *
     * @return güncellenen satır sayısı (önceki bildirim yoksa 0)
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE notifications
            SET title = :title, content = :content, is_read = false, read_at = null,
                created_at = now(), updated_at = now()
            WHERE recipient_id = :recipientId AND type = :type
              AND reference_type = :referenceType AND reference_id = :referenceId
            """, nativeQuery = true)
    int replaceExisting(@Param("recipientId") Long recipientId,
                        @Param("type") String type,
                        @Param("title") String title,
                        @Param("content") String content,
                        @Param("referenceType") String referenceType,
                        @Param("referenceId") Long referenceId);

    /** Oturum açmış kullanıcının tüm okunmamış bildirimlerini tek sorguda okundu işaretler. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Notification n
            set n.isRead = true, n.readAt = :now
            where n.recipient.id = :recipientId and n.isRead = false
            """)
    int markAllReadForRecipient(@Param("recipientId") Long recipientId, @Param("now") Instant now);
}
