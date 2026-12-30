import { useEffect, useRef, useState } from 'react';

interface Pending { message: string; resolve: (answer: boolean) => void; }
let show: ((pending: Pending) => void) | null = null;

/** Sayfa içinde "emin misiniz" sorar. Tarayıcının kendi penceresi bazı uygulama içi tarayıcılarda hiç açılmıyor. */
export function askConfirm(message: string): Promise<boolean> {
  if (!show) return Promise.resolve(window.confirm(message));
  return new Promise((resolve) => show?.({ message, resolve }));
}

export default function ConfirmHost() {
  const [pending, setPending] = useState<Pending | null>(null);
  const box = useRef<HTMLDivElement>(null);
  const cancelButton = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    // Yeni soru gelirse cevapsız kalan eskisi "hayır" sayılır.
    show = (next) => setPending((old) => { old?.resolve(false); return next; });
    return () => { show = null; };
  }, []);

  useEffect(() => {
    if (!pending) return;
    const before = document.activeElement as HTMLElement | null;
    cancelButton.current?.focus();
    return () => before?.focus?.();
  }, [pending]);

  if (!pending) return null;
  const answer = (value: boolean) => { pending.resolve(value); setPending(null); };
  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'Escape') { answer(false); return; }
    if (e.key !== 'Tab') return;
    const buttons = Array.from(box.current?.querySelectorAll('button') ?? []);
    e.preventDefault();
    buttons[(buttons.indexOf(document.activeElement as HTMLButtonElement) + 1) % buttons.length]?.focus();
  };
  return (
    <div className="fixed inset-0 z-[90] grid place-items-center bg-ink-900/50 p-4" onClick={(e) => { if (e.target === e.currentTarget) answer(false); }}>
      <div ref={box} role="alertdialog" aria-modal="true" aria-labelledby="onay-sorusu" className="w-full max-w-sm rounded-2xl bg-white p-6 shadow-xl" onKeyDown={onKeyDown}>
        <p id="onay-sorusu" className="text-base font-semibold leading-relaxed text-ink-900">{pending.message}</p>
        <div className="mt-6 grid grid-cols-2 gap-3">
          <button ref={cancelButton} type="button" className="btn-outline w-full" onClick={() => answer(false)}>Vazgeç</button>
          <button type="button" className="btn-primary w-full" onClick={() => answer(true)}>Evet</button>
        </div>
      </div>
    </div>
  );
}
