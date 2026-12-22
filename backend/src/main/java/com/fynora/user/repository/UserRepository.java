package com.fynora.user.repository;

import com.fynora.user.entity.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Kullanıcı varlıkları için temel veri erişim arayüzü.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    List<User> findByGlobalRole(User.GlobalRole globalRole);

    /** Bildirim hedeflemesi için yalnızca belirtilen global rolde ve durumda (ör. ACTIVE) kullanıcılar. */
    List<User> findByGlobalRoleAndStatus(User.GlobalRole globalRole, User.UserStatus status);
}
