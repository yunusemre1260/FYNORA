import { describe, expect, it } from 'vitest';
import { z } from 'zod';

const reportSchema = z.object({
  title: z.string().trim().min(1).max(200),
  description: z.string().trim().min(1).max(5000),
  location: z.string().trim().min(1).max(255),
  incidentAt: z.string().refine((v) => !Number.isNaN(new Date(v).getTime()) && new Date(v).getTime() <= Date.now() + 5 * 60000, 'Gelecekte tarih'),
});

describe('report form validation rules', () => {
  it('accepts a valid payload', () => {
    const result = reportSchema.safeParse({ title: 'Kayıp cüzdan', description: 'Kütüphanede kaldı', location: 'Merkez', incidentAt: '2026-12-01T10:00:00.000Z' });
    expect(result.success).toBe(true);
  });
  it('rejects empty required fields', () => {
    const result = reportSchema.safeParse({ title: '', description: '', location: '', incidentAt: '2026-12-01T10:00:00.000Z' });
    expect(result.success).toBe(false);
  });
  it('rejects a future incident date beyond tolerance', () => {
    const future = new Date(Date.now() + 3600000).toISOString();
    expect(reportSchema.safeParse({ title: 'a', description: 'b', location: 'c', incidentAt: future }).success).toBe(false);
  });
});
