package com.fynora.user.service;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.privacy.service.PrivacyNoticeShownEvent;
import com.fynora.security.JwtService;
import com.fynora.user.dto.AuthResponse;
import com.fynora.user.dto.LoginRequest;
import com.fynora.user.dto.RegisterRequest;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.Locale;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kullanıcı kaydı ve giriş iş mantığı.
 *
 * <ul>
 *   <li>E-posta benzersizliği hem {@code existsByEmail} kontrolü hem de veritabanı
 *       benzersizlik kısıtı ile garanti edilir (yarış durumuna karşı).</li>
 *   <li>Şifreler {@link PasswordEncoder} (BCrypt) ile özetlenir; düz metin veya özet
 *       hiçbir log'a veya API yanıtına yazılmaz.</li>
 *   <li>Yeni kullanıcılar daima {@code USER} global rolü ve {@code ACTIVE} durumunda
 *       oluşturulur; kayıt sırasında yönetici rolü alınamaz.</li>
 *   <li>Hatalı girişte e-postanın kayıtlı olup olmadığını ele vermeyen tek bir genel
 *       mesaj döner.</li>
 * </ul>
 */
@Service
public class AuthService {

    /** Kimlik doğrulama hatalarında kullanılan tek genel mesaj (hesap ele verme yok). */
    static final String BAD_CREDENTIALS_MESSAGE = "E-posta veya şifre hatalı.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final InstitutionAccessService institutionAccessService;
    private final ApplicationEventPublisher events;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
                       InstitutionAccessService institutionAccessService, ApplicationEventPublisher events) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.institutionAccessService = institutionAccessService;
        this.events = events;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw ApiException.duplicate("Bu e-posta adresi ile kayıtlı bir kullanıcı zaten mevcut.");
        }

        // BCrypt en fazla 72 bayt işler; Türkçe harfler 2 bayt tuttuğu için karakter sınırı tek başına yetmez.
        if (request.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Şifre çok uzun; daha kısa bir şifre seçin.");
        }

        User user = new User();
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        // Rol istekten gelmez: her yeni kullanıcı USER olarak başlar.
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // existsByEmail kontrolü ile kaydetme arasındaki yarışa karşı veritabanı kısıtı yedek garantidir.
            throw ApiException.duplicate("Bu e-posta adresi ile kayıtlı bir kullanıcı zaten mevcut.");
        }
        if (request.privacyNoticeVersion() != null) {
            events.publishEvent(new PrivacyNoticeShownEvent(user.getId(), request.privacyNoticeVersion()));
        }
        events.publishEvent(new UserRegisteredEvent(user.getId()));
        return toAuthResponse(user);
    }

    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(normalizeEmail(request.email()))
                .orElseThrow(AuthService::badCredentials);
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())
                || user.getStatus() != User.UserStatus.ACTIVE) {
            throw badCredentials();
        }
        return toAuthResponse(user);
    }

    private static ApiException badCredentials() {
        return new ApiException(ErrorCode.UNAUTHORIZED, BAD_CREDENTIALS_MESSAGE);
    }

    private AuthResponse toAuthResponse(User user) {
        return AuthResponse.of(user, institutionAccessService.hasAnyManagerRole(user.getId()),
                jwtService.generateAccessToken(user), jwtService.accessTokenValiditySeconds());
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
