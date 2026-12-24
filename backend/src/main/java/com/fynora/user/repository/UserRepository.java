package com.fynora.user.repository;

import com.fynora.user.entity.User;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Kullanıcı varlıkları için temel veri erişim arayüzü.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Bu andan önce verilmiş oturumlar geçersizdir; hiç sonlandırılmadıysa boş döner. */
    @Query("select u.sessionsValidFrom from User u where u.id = :id and u.sessionsValidFrom is not null")
    Optional<Instant> findSessionsValidFrom(@Param("id") Long id);

    List<User> findByGlobalRole(User.GlobalRole globalRole);

    /** Bildirim hedeflemesi için yalnızca belirtilen global rolde ve durumda (ör. ACTIVE) kullanıcılar. */
    List<User> findByGlobalRoleAndStatus(User.GlobalRole globalRole, User.UserStatus status);
}
