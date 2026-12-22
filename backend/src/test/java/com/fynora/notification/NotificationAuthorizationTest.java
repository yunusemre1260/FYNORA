package com.fynora.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.notification.dto.NotificationResponse;
import com.fynora.notification.dto.ReadAllResponse;
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.notification.service.NotificationService;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gerçek PostgreSQL üzerinde bildirim yetkilendirme (IDOR) testleri:
 * kullanıcı yalnızca kendi bildirimlerini listeleyebilir, okuyabilir ve okundu işaretleyebilir.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class NotificationAuthorizationTest {

    @Autowired
    private NotificationService notificationService;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private UserRepository userRepository;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void user_cannotListOrModifyAnotherUsersNotifications() {
        User userA = saveUser("auth-a");
        User userB = saveUser("auth-b");
        Notification notificationA = saveNotification(userA, NotificationType.SYSTEM, "A bildirimi");
        Notification notificationB = saveNotification(userB, NotificationType.SYSTEM, "B bildirimi");

        authenticate(userA);
        Page<NotificationResponse> pageA = notificationService.listMy(PageRequest.of(0, 20));
        assertThat(pageA.getContent()).extracting(NotificationResponse::id)
                .containsExactly(notificationA.getId())
                .doesNotContain(notificationB.getId());

        // Başka kullanıcının bildirimini okundu işaretleme engellenir ve durumu değişmez.
        assertThatThrownBy(() -> notificationService.markRead(notificationB.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        // read-all yalnızca oturum açmış kullanıcının bildirimlerini günceller.
        ReadAllResponse result = notificationService.markAllRead();
        assertThat(result.updatedCount()).isEqualTo(1);
        assertThat(notificationService.unreadCount().unreadCount()).isZero();

        authenticate(userB);
        assertThat(notificationService.listMy(PageRequest.of(0, 20)).getContent())
                .extracting(NotificationResponse::id).containsExactly(notificationB.getId());
        assertThat(notificationService.unreadCount().unreadCount()).isEqualTo(1L);
    }

    // --- Yardımcılar ---

    private void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private User saveUser(String prefix) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Auth " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        return userRepository.save(user);
    }

    private Notification saveNotification(User recipient, NotificationType type, String title) {
        Notification notification = new Notification();
        notification.setRecipient(recipient);
        notification.setType(type);
        notification.setTitle(title);
        notification.setContent(title + " içeriği");
        notification.setRead(false);
        return notificationRepository.saveAndFlush(notification);
    }
}
