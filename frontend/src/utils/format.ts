import type { FlagReason, PrivacyRequestType,  ClaimStatus, MatchStatus, ReportStatus, ReportType } from '../types/api';

export const formatDate = (value?: string | null) => value ? new Intl.DateTimeFormat('tr-TR', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value)) : '—';
export const formatDay = (value?: string | null) => value ? new Intl.DateTimeFormat('tr-TR', { dateStyle: 'medium' }).format(new Date(value)) : '—';
export const toLocalInput = (iso?: string | null) => {
  const date = iso ? new Date(iso) : new Date();
  const offset = date.getTimezoneOffset() * 60000;
  return new Date(date.getTime() - offset).toISOString().slice(0, 16);
};
export const fromLocalInput = (value: string) => new Date(value).toISOString();

export const reportTypeLabel = (type: ReportType) => type === 'LOST' ? 'Kayıp' : 'Buluntu';
export const reportStatusLabel: Record<ReportStatus, string> = { PENDING_REVIEW: 'İncelemede', PUBLISHED: 'Yayında', REJECTED: 'Reddedildi', CLOSED: 'Kapatıldı', ARCHIVED: 'Arşivlendi' };
export const matchStatusLabel: Record<MatchStatus, string> = { PENDING: 'Öneri', ACCEPTED: 'Kabul edildi', REJECTED: 'Reddedildi', EXPIRED: 'Süresi doldu' };
export const flagReasonLabel: Record<FlagReason, string> = { FAKE: 'İlan gerçek değil', PERSONAL_DATA: 'Kişisel bilgi görünüyor', INAPPROPRIATE: 'Uygunsuz içerik var' };
export const claimStatusLabel: Record<ClaimStatus, string> = { PENDING: 'Bekliyor', APPROVED: 'Onaylandı', REJECTED: 'Reddedildi', CANCELLED: 'İptal edildi', COMPLETED: 'Tamamlandı' };
export const handoverStatusLabel = (status: string) => status === 'COMPLETED' ? 'Tamamlandı' : status === 'CANCELLED' ? 'İptal edildi' : status;

export const badgeForReportStatus = (status: ReportStatus) => ({ PENDING_REVIEW: 'bg-amber-100 text-amber-800', PUBLISHED: 'bg-brand-100 text-brand-900', REJECTED: 'bg-red-100 text-red-700', CLOSED: 'bg-ink-100 text-ink-600', ARCHIVED: 'bg-sand-200 text-sand-600' }[status]);
export const badgeForClaimStatus = (status: ClaimStatus) => ({ PENDING: 'bg-amber-100 text-amber-800', APPROVED: 'bg-brand-100 text-brand-900', REJECTED: 'bg-red-100 text-red-700', CANCELLED: 'bg-ink-100 text-ink-600', COMPLETED: 'bg-emerald-100 text-emerald-800' }[status]);
export const badgeForMatchStatus = (status: MatchStatus) => ({ PENDING: 'bg-brand-100 text-brand-900', ACCEPTED: 'bg-emerald-100 text-emerald-800', REJECTED: 'bg-red-100 text-red-700', EXPIRED: 'bg-ink-100 text-ink-600' }[status]);

const confidenceLabels: Record<string, string> = { HIGH: 'Yüksek benzerlik', MEDIUM: 'Orta benzerlik', LOW: 'Düşük benzerlik' };
/** Backend'deki eşiklerle aynı (MatchQueryService.confidenceLabel). */
export function confidenceText(scorePercent: number): string {
  return confidenceLabels[scorePercent >= 80 ? 'HIGH' : scorePercent >= 65 ? 'MEDIUM' : 'LOW'];
}

/** Kanun m. 11'deki haklar. */
export const privacyRequestTypes: Record<PrivacyRequestType, string> = {
  INFORMATION: 'Verilerim hakkında bilgi istiyorum',
  CORRECTION: 'Yanlış veya eksik bilginin düzeltilmesini istiyorum',
  ERASURE: 'Verilerimin silinmesini istiyorum',
  THIRD_PARTY_NOTICE: 'Düzeltme veya silmenin aktarılan taraflara bildirilmesini istiyorum',
  AUTOMATED_ANALYSIS_OBJECTION: 'Otomatik eşleştirme sonucuna itiraz ediyorum',
  DAMAGES: 'Zararımın giderilmesini istiyorum',
};
