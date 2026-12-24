package com.fynora.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Uygulama genelinde kullanılan standart hata kodları ve karşılık gelen HTTP durumları.
 */
public enum ErrorCode {

    /** İstek gövdesi veya parametreleri doğrulamadan geçemedi. */
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST),

    /** İstenen kaynak bulunamadı. */
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND),

    /** Aynı benzersiz değere sahip bir kayıt zaten mevcut. */
    DUPLICATE_RESOURCE(HttpStatus.CONFLICT),

    /** İş kuralı ihlali (ör. geçersiz durum geçişi). */
    BUSINESS_RULE_VIOLATION(HttpStatus.CONFLICT),

    /** İstek yöntemi bu kaynak için desteklenmiyor. */
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),

    /** Kimlik doğrulaması yapılmadı veya geçersiz. */
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED),

    /** Kimlik doğrulandı ancak yetki yetersiz. */
    FORBIDDEN(HttpStatus.FORBIDDEN),

    /** Yüklenen dosya izin verilen boyutu aşıyor. */
    PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE),

    /** Kısa sürede çok fazla deneme yapıldı. */
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS),

    /** Gerekli bir dış hizmet şu an kullanılamıyor. */
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),

    /** Yakalanmamış, beklenmeyen sunucu hatası. */
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus httpStatus;

    ErrorCode(HttpStatus httpStatus) {
        this.httpStatus = httpStatus;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }
}
