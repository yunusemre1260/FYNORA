import { describe, expect, it } from 'vitest';
import { badgeForClaimStatus, claimStatusLabel, formatDate, fromLocalInput, handoverStatusLabel, reportTypeLabel, toLocalInput } from '../utils/format';

describe('format utilities', () => {
  it('maps report types to Turkish labels', () => {
    expect(reportTypeLabel('LOST')).toBe('Kayıp');
    expect(reportTypeLabel('FOUND')).toBe('Buluntu');
  });
  it('maps claim statuses and returns a badge class', () => {
    expect(claimStatusLabel.PENDING).toBe('Bekliyor');
    expect(handoverStatusLabel('COMPLETED')).toBe('Tamamlandı');
    expect(badgeForClaimStatus('COMPLETED')).toContain('emerald');
  });
  it('formats invalid date safely', () => {
    expect(formatDate(null)).toBe('—');
  });
  it('round-trips datetime-local input to ISO', () => {
    const iso = fromLocalInput('2026-12-01T10:00');
    expect(new Date(iso).getTime()).not.toBeNaN();
    expect(toLocalInput(iso)).toBe('2026-12-01T10:00');
  });
});
