package com.fynora.user.service;

/** Şifre değişikliği kesinleşince hesap sahibi e-postayla uyarılır. */
public record PasswordChangedEvent(Long userId) {
}
