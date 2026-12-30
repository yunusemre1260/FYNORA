/**
 * KVKK aydınlatma metninde görünen veri sorumlusu bilgileri.
 * Boş bırakılırsa metnin üstünde "tamamlanmadı" uyarısı gösterilir. Gerçek kullanıcı kabul etmeden önce doldurun.
 */
export const dataController = {
  name: 'Yunus Emre Doğan',
  contactEmail: 'fynoradestek@gmail.com',
};

/**
 * Aydınlatma metninin sürümü (yayımlandığı tarih). Metin veya yukarıdaki bilgiler her değiştiğinde güncelleyin:
 * kimin hangi metni ne zaman gördüğü bu değerle kaydedilir ve kullanıcılara yeni metin panelde duyurulur.
 */
export const privacyNoticeVersion = '2026-12-30.2';

/** Yeni hesap açılabilir mi? Asıl engel sunucudadır (FYNORA_REGISTRATION_OPEN); ikisi birlikte değiştirilmelidir. */
export const registrationOpen = false;
