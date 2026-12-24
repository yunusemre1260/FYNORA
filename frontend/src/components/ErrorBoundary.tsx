import { Component, type ReactNode } from 'react';

const RELOAD_KEY = 'fynora_reload_at';

/** Yeni sürüm yayınlanınca açık sekmedeki eski dosya adresleri geçersiz kalır; sayfa bir kez yenilenir. */
window.addEventListener('vite:preloadError', (event) => {
  const last = Number(sessionStorage.getItem(RELOAD_KEY) ?? 0);
  if (Date.now() - last < 30000) return;
  event.preventDefault();
  sessionStorage.setItem(RELOAD_KEY, String(Date.now()));
  window.location.reload();
});

/** Beklenmeyen bir ekran hatasında boş sayfa yerine anlaşılır bir mesaj gösterir. */
export default class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() { return { failed: true }; }

  render() {
    if (!this.state.failed) return this.props.children;
    return (
      <main className="grid min-h-screen place-items-center px-6 text-center">
        <div role="alert">
          <h1 className="font-display text-3xl font-semibold">Sayfa açılamadı</h1>
          <p className="mt-3 text-sm text-ink-600">Beklenmeyen bir hata oluştu. Sayfayı yenileyip tekrar deneyin.</p>
          <button className="btn-primary mt-6" onClick={() => window.location.reload()}>Sayfayı Yenile</button>
        </div>
      </main>
    );
  }
}
