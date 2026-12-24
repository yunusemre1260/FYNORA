package com.fynora.user.repository;

import com.fynora.user.entity.PasswordResetToken;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** Kodu tüketir. Aynı kodla gelen eşzamanlı isteklerden yalnızca biri 1 alır. */
    @Modifying
    @Query("delete from PasswordResetToken t where t.tokenHash = :hash and t.expiresAt > :now")
    int consume(@Param("hash") String hash, @Param("now") Instant now);

    /** Kullanıcının eski kodlarını ve herkesin süresi dolmuş kodlarını siler. */
    @Modifying
    @Query("delete from PasswordResetToken t where t.userId = :userId or t.expiresAt <= :now")
    int deleteForUserAndExpired(@Param("userId") Long userId, @Param("now") Instant now);
}
