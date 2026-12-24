package com.fynora.notification.mail;

/**
 * E-postayla da duyurulacak bir bildirim. İşlem kesinleştikten sonra işlenir.
 *
 * @param path      e-postadaki düğmenin açacağı site içi yol
 * @param throttled kısa sürede üst üste gelebilen türlerde (eşleşme) e-posta seyreltilir
 */
public record NotificationMailEvent(Long recipientId, String title, String content, String path, boolean throttled) {
}
