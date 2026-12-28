package com.fynora.privacy.service;

/** Kullanıcıya aydınlatma metninin bir sürümü gösterildi. */
public record PrivacyNoticeShownEvent(Long userId, String version) {
}
