package com.fynora.user.service;

/** Kayıt kesinleşince doğrulama e-postası gönderilir. */
public record UserRegisteredEvent(Long userId) {
}
