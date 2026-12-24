package com.fynora.user.dto;

import jakarta.validation.constraints.NotNull;

/** Bildirim e-postalarını açma/kapatma isteği. */
public record EmailNotificationsRequest(@NotNull(message = "Seçim boş bırakılamaz.") Boolean enabled) {
}
