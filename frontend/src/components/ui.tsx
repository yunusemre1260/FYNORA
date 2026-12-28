import type { ReactNode } from 'react';
import { AlertCircle, ChevronLeft, ChevronRight, Inbox, LoaderCircle } from 'lucide-react';

export function Spinner({ label = 'Yükleniyor…' }: { label?: string }) {
  return <div className="flex items-center justify-center gap-2 py-12 text-sm text-ink-400"><LoaderCircle className="h-5 w-5 animate-spin text-brand-600" />{label}</div>;
}
export function ErrorBox({ message }: { message: string }) {
  return <div role="alert" className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700"><AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />{message}</div>;
}
export function EmptyState({ title, hint, action }: { title: string; hint?: string; action?: ReactNode }) {
  return <div className="flex flex-col items-center justify-center gap-3 rounded-2xl border border-dashed border-ink-200 bg-white/60 px-6 py-12 text-center"><Inbox className="h-8 w-8 text-ink-200" /><p className="font-semibold text-ink-800">{title}</p>{hint && <p className="max-w-md text-sm text-ink-400">{hint}</p>}{action}</div>;
}
export function PageHeader({ eyebrow, title, description, action }: { eyebrow?: string; title: string; description?: string; action?: ReactNode }) {
  return <div className="mb-7 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between"><div>{eyebrow && <p className="mb-1 text-xs font-extrabold uppercase tracking-[0.18em] text-brand-600">{eyebrow}</p>}<h1 className="font-display text-3xl font-semibold text-ink-900 sm:text-4xl">{title}</h1>{description && <p className="mt-2 max-w-2xl text-sm text-ink-400">{description}</p>}</div>{action}</div>;
}
export function Pagination({ page, totalPages, onChange }: { page: number; totalPages: number; onChange: (page: number) => void }) {
  if (totalPages <= 1) return null;
  return <div className="mt-6 flex items-center justify-center gap-3 text-sm"><button className="btn-outline px-3 py-1.5" disabled={page <= 0} onClick={() => onChange(page - 1)}><ChevronLeft className="h-4 w-4" />Önceki</button><span className="text-ink-400">{page + 1} / {totalPages}</span><button className="btn-outline px-3 py-1.5" disabled={page >= totalPages - 1} onClick={() => onChange(page + 1)}>Sonraki<ChevronRight className="h-4 w-4" /></button></div>;
}
/** Yükleme öncesi hatırlatma. Açık rıza değildir; dosyada başkasına ait veya gereksiz kişisel bilgi olmadığını sorar. */
export function FileSafetyCheck({ checked, onChange }: { checked: boolean; onChange: (checked: boolean) => void }) {
  return <label className="flex items-start gap-2 text-xs leading-relaxed text-ink-600"><input type="checkbox" className="mt-0.5 h-4 w-4 shrink-0 accent-brand-700" checked={checked} onChange={(e) => onChange(e.target.checked)} /><span>Dosyada kimlik numarası, kart numarası, yüz veya sağlık bilgisi görünmüyor.</span></label>;
}
export const FILE_SAFETY_ERROR = 'Yüklemeden önce dosyada kişisel bilgi görünmediğini işaretleyin.';
export function Field({ label, error, children }: { label: string; error?: string; children: ReactNode }) {
  return <label className="block"><span className="label">{label}</span>{children}{error && <span className="mt-1 block text-xs font-medium text-red-600">{error}</span>}</label>;
}
