package com.fynora.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gerçek PostgreSQL güvenlik regresyon testi: geçerli JWT taşısa bile SUSPENDED kullanıcı
 * korumalı işlemlerde kimlik doğrulanmış kullanıcı olarak kabul edilmez.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class CurrentUserStatusIntegrationTest {

    @Autowired
    private CurrentUserService currentUserService;
    @Autowired
    private UserRepository userRepository;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void activeUser_isResolvedFromSecurityContext() {
        User active = saveUser(User.UserStatus.ACTIVE);
        authenticate(active);

        assertThat(currentUserService.requireCurrentUser().getId()).isEqualTo(active.getId());
    }

    @Test
    void suspendedUser_withValidTokenIdentity_isRejectedAsUnauthorized() {
        User suspended = saveUser(User.UserStatus.SUSPENDED);
        authenticate(suspended);

        assertThat(currentUserService.currentUserOrNull()).isEmpty();
        assertThatThrownBy(() -> currentUserService.requireCurrentUser())
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    private void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private User saveUser(User.UserStatus status) {
        User user = new User();
        user.setEmail("status-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Status Test");
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(status);
        return userRepository.saveAndFlush(user);
    }
}
