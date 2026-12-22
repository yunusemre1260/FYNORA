package com.fynora.security;

import com.fynora.common.exception.ApiException;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.Optional;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * JWT'deki {@code sub} (kullanıcı kimliği) üzerinden, her istekte güncel
 * {@link User} kaydını çözer. Kimlik doğrulama bilgisi yalnızca güvenlik bağlamından
 * alınır; istemcinin gönderdiği herhangi bir kullanıcı/rol alanına güvenilmez.
 */
@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Kimlik doğrulanmış kullanıcıyı döner; yoksa 401 fırlatır. */
    public User requireCurrentUser() {
        return currentUserOrNull()
                .orElseThrow(() -> ApiException.unauthorized("Bu işlem için kimlik doğrulaması gereklidir."));
    }

    /** Kimlik doğrulanmışsa kullanıcıyı, anonim ise boş döner. */
    public Optional<User> currentUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        Long userId;
        try {
            userId = Long.valueOf(authentication.getName());
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        // Askıya alınmış (SUSPENDED) hesaplar, geçerli bir JWT taşısalar bile korumalı işlemlere erişemez.
        return userRepository.findById(userId)
                .filter(user -> user.getStatus() == User.UserStatus.ACTIVE);
    }

    public static boolean isSuperAdmin(User user) {
        return user != null && user.getGlobalRole() == User.GlobalRole.SUPER_ADMIN;
    }
}
