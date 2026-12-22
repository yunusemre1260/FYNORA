package com.fynora.user.dto;

import com.fynora.user.entity.User;

/**
 * Başarılı kayıt ve giriş yanıtı gövdesi.
 *
 * <p>Şifre veya şifre özeti ({@code passwordHash}) hiçbir koşulda bu yanıtta yer almaz.</p>
 *
 * @param id                 kullanıcı kimliği
 * @param fullName           ad-soyad
 * @param email              e-posta
 * @param role               global rol (ör. {@code USER})
 * @param institutionManager en az bir kurumda yönetici mi (yalnızca arayüz menüsü için; yetki sunucuda doğrulanır)
 * @param accessToken        JWT access token
 * @param tokenType          token türü ({@code Bearer})
 * @param expiresInSeconds  token geçerlilik süresi (saniye)
 */
public record AuthResponse(
        Long id,
        String fullName,
        String email,
        String role,
        boolean institutionManager,
        String accessToken,
        String tokenType,
        long expiresInSeconds) {

    public static AuthResponse of(User user, boolean institutionManager, String accessToken, long expiresInSeconds) {
        return new AuthResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getGlobalRole().name(),
                institutionManager,
                accessToken,
                "Bearer",
                expiresInSeconds);
    }
}
