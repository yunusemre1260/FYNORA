package com.fynora.user.dto;

import com.fynora.privacy.dto.PrivacyDtos;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Kayıt isteği gövdesi.
 *
 * <p>Bilinçli olarak rol alanı içermez: kayıt sırasında rol seçilemez, her yeni
 * kullanıcı varsayılan olarak {@code USER} global rolü ile oluşturulur. İstek
 * gövdesine eklenen rol alanları yok sayılır.</p>
 */
public record RegisterRequest(

        @NotBlank(message = "Ad-soyad boş bırakılamaz.")
        @Size(max = 150, message = "Ad-soyad en fazla 150 karakter olabilir.")
        String fullName,

        @NotBlank(message = "E-posta boş bırakılamaz.")
        @Email(message = "Geçerli bir e-posta adresi giriniz.")
        @Size(max = 255, message = "E-posta en fazla 255 karakter olabilir.")
        String email,

        @NotBlank(message = "Şifre boş bırakılamaz.")
        @Size(min = 8, max = 72, message = "Şifre en az 8, en fazla 72 karakter olmalıdır.")
        String password,

        /** Kayıt ekranında gösterilen aydınlatma metninin sürümü; rıza değildir ve kaydın koşulu değildir. */
        @Pattern(regexp = PrivacyDtos.VERSION_PATTERN, message = "Metin sürümü geçersiz.")
        String privacyNoticeVersion) {

    public RegisterRequest(String fullName, String email, String password) {
        this(fullName, email, password, null);
    }
}
