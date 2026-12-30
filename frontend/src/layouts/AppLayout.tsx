import { Suspense, useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  Bell, Building2, ClipboardCheck, Compass, FilePlus2, FileSearch, FolderTree, LayoutDashboard,
  LogOut, Menu, MapPin, Scale, ShieldCheck, Sparkles, UserRound, X, LockKeyhole,
} from 'lucide-react';
import { Spinner } from '../components/ui';
import { useAuth } from '../contexts/AuthContext';
import { notificationApi } from '../services/endpoints';
import { registrationOpen } from '../config/site';

export function Brand({ light = false, compact = false }: { light?: boolean; compact?: boolean }) {
  return (
    <Link to="/" className="group flex items-center gap-2.5">
      <span className={`grid h-9 w-9 place-items-center rounded-xl transition-transform duration-300 group-hover:-rotate-6 ${light ? 'bg-white text-ink-900' : 'bg-ink-900 text-brand-300'}`}>
        <MapPin className="h-[18px] w-[18px]" strokeWidth={2.2} />
      </span>
      {!compact && <span className={`font-display text-[22px] font-semibold leading-none tracking-tight ${light ? 'text-white' : 'text-ink-900'}`}>FYNORA</span>}
    </Link>
  );
}

const iconProps = { className: 'h-4 w-4', strokeWidth: 2 };

function SkipLink() {
  return <a href="#icerik" className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-[100] focus:rounded-xl focus:bg-ink-900 focus:px-4 focus:py-3 focus:text-sm focus:font-semibold focus:text-white">İçeriğe geç</a>;
}

export default function AppLayout() {
  const { session, logout, isSuperAdmin, canManage } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const isAdminArea = location.pathname.startsWith('/yonetim') && canManage;
  const [open, setOpen] = useState(false);
  const [unread, setUnread] = useState(0);

  useEffect(() => { setOpen(false); }, [location.pathname]);

  useEffect(() => {
    if (!session) { setUnread(0); return; }
    let active = true;
    const load = () => notificationApi.unreadCount().then((r) => { if (active) setUnread(r.unreadCount); }).catch(() => undefined);
    load();
    const timer = window.setInterval(load, 60000);
    return () => { active = false; window.clearInterval(timer); };
  }, [session]);

  const userLinks = [
    { to: '/panel', label: 'Panel', icon: LayoutDashboard, end: true },
    { to: '/panel/ilan/yeni', label: 'Yeni İlan', icon: FilePlus2 },
    { to: '/panel/ilanlarim', label: 'İlanlarım', icon: FileSearch },
    { to: '/panel/taleplerim', label: 'Taleplerim', icon: Scale },
  ];
  const adminLinks = [
    { to: '/yonetim', label: 'Genel Bakış', icon: LayoutDashboard, end: true },
    { to: '/yonetim/ilanlar', label: 'Moderasyon', icon: ClipboardCheck },
    { to: '/yonetim/talepler', label: 'Sahiplik Talepleri', icon: Scale },
    { to: '/yonetim/eslesmeler', label: 'Eşleşmeler', icon: Sparkles },
    ...(isSuperAdmin ? [{ to: '/yonetim/kurumlar', label: 'Kurumlar', icon: Building2 }, { to: '/yonetim/kategoriler', label: 'Kategoriler', icon: FolderTree }, { to: '/yonetim/kvkk', label: 'KVKK Başvuruları', icon: LockKeyhole }] : []),
  ];
  const linkClass = ({ isActive }: { isActive: boolean }) => `nav-link ${isActive ? 'nav-link-active' : ''}`;
  const mobileLink = ({ isActive }: { isActive: boolean }) => `flex items-center gap-2.5 rounded-xl px-3 py-2.5 text-sm font-semibold transition ${isActive ? 'bg-white text-ink-900 shadow-sm ring-1 ring-ink-100' : 'text-ink-600 hover:bg-ink-50'}`;

  if (isAdminArea) {
    return (
      <div className="min-h-screen bg-sand-50 lg:flex print:block">
        <SkipLink />
        <aside className="fixed inset-y-0 left-0 z-40 hidden w-64 flex-col border-r border-ink-100 bg-white/90 p-5 backdrop-blur-xl lg:flex print:hidden">
          <div className="flex items-center justify-between px-1"><Brand /><span className="rounded-full bg-brand-50 px-2 py-0.5 text-[10px] font-extrabold uppercase tracking-wider text-brand-700">Admin</span></div>
          <nav className="mt-8 flex-1 space-y-1">
            <p className="px-3 pb-2 text-[10px] font-extrabold uppercase tracking-[0.2em] text-ink-400">Yönetim</p>
            {adminLinks.map((l) => <NavLink key={l.to} to={l.to} end={l.end} className={linkClass}><l.icon {...iconProps} />{l.label}</NavLink>)}
            <div className="divider my-5" />
            <p className="px-3 pb-2 text-[10px] font-extrabold uppercase tracking-[0.2em] text-ink-400">Platform</p>
            <NavLink to="/ilanlar" className="nav-link"><Compass {...iconProps} />İlanlara Dön</NavLink>
            <NavLink to="/panel" className="nav-link"><UserRound {...iconProps} />Kullanıcı Paneli</NavLink>
          </nav>
          <div className="rounded-2xl bg-ink-900 p-4 text-white">
            <div className="flex items-center gap-2 text-xs font-bold text-brand-300"><ShieldCheck className="h-4 w-4" />Yönetici Oturumu</div>
            <p className="mt-2 truncate text-sm font-semibold">{session?.user.fullName}</p>
            <p className="truncate text-[11px] text-ink-300">{session?.user.email}</p>
            <button className="mt-3 flex w-full items-center justify-center gap-2 rounded-xl bg-white/10 px-3 py-2 text-xs font-semibold hover:bg-white/20" onClick={() => { logout(); navigate('/'); }}><LogOut className="h-3.5 w-3.5" />Çıkış Yap</button>
          </div>
        </aside>
        <div className="flex min-w-0 flex-1 flex-col lg:pl-64 print:pl-0">
          <header className="sticky top-0 z-30 flex h-16 items-center justify-between gap-3 border-b border-ink-100 bg-sand-50/85 px-4 backdrop-blur-xl sm:px-8 lg:hidden print:hidden">
            <Brand /><button className="rounded-xl border border-ink-100 bg-white p-2 text-ink-700" onClick={() => setOpen(true)} aria-label="Menüyü aç"><Menu className="h-5 w-5" /></button>
          </header>
          {open && (
            <div className="fixed inset-0 z-50 lg:hidden">
              <button className="absolute inset-0 bg-ink-900/40 backdrop-blur-sm" onClick={() => setOpen(false)} aria-label="Menüyü kapat" />
              <div className="absolute inset-y-0 right-0 w-72 animate-rise bg-white p-5 shadow-soft">
                <div className="flex items-center justify-between"><Brand /><button className="rounded-xl p-2 text-ink-500 hover:bg-ink-50" onClick={() => setOpen(false)} aria-label="Kapat"><X className="h-5 w-5" /></button></div>
                <nav className="mt-6 space-y-1">{adminLinks.map((l) => <NavLink key={l.to} to={l.to} end={l.end} className={mobileLink} onClick={() => setOpen(false)}><l.icon {...iconProps} />{l.label}</NavLink>)}</nav>
                <button className="mt-6 flex w-full items-center gap-2 rounded-xl px-3 py-2 text-sm font-semibold text-red-600" onClick={() => { logout(); setOpen(false); navigate('/'); }}><LogOut className="h-4 w-4" />Çıkış Yap</button>
              </div>
            </div>
          )}
          <main id="icerik" tabIndex={-1} className="focus-visible:ring-0 focus-visible:ring-offset-0 mx-auto w-full max-w-6xl flex-1 px-4 py-7 sm:px-8 sm:py-9"><Suspense fallback={<Spinner />}><Outlet /></Suspense></main>
        </div>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen flex-col">
      <SkipLink />
      <header className="sticky top-0 z-40 border-b border-ink-100/80 bg-sand-50/80 backdrop-blur-xl">
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-3 px-4 sm:px-6">
          <div className="flex items-center gap-4 xl:gap-7">
            <Brand />
            <nav className="hidden items-center gap-0.5 whitespace-nowrap rounded-xl bg-ink-50/70 p-1 lg:flex lg:[&_svg]:hidden xl:[&_svg]:block">
              <NavLink to="/ilanlar" className={linkClass}><Compass {...iconProps} />İlanlar</NavLink>
              {session && userLinks.map((l) => <NavLink key={l.to} to={l.to} end={l.end} className={linkClass}><l.icon {...iconProps} />{l.label}</NavLink>)}
              {session && canManage && <NavLink to="/yonetim" className={linkClass}><ShieldCheck {...iconProps} />Yönetim</NavLink>}
            </nav>
          </div>
          <div className="flex items-center gap-1.5">
            {session ? (
              <>
                <Link to="/panel/bildirimler" className="relative rounded-xl p-2 text-ink-500 transition hover:bg-white hover:text-ink-900" aria-label={unread > 0 ? `Bildirimler, ${unread > 99 ? '99+' : unread} okunmamış` : 'Bildirimler'}>
                  <Bell className="h-[18px] w-[18px]" />{unread > 0 && <span className="absolute -right-0.5 -top-0.5 grid h-5 min-w-5 place-items-center rounded-full bg-coral px-1 text-[10px] font-bold text-white ring-2 ring-sand-50">{unread > 99 ? '99+' : unread}</span>}
                </Link>
                <Link to="/panel/profil" className="hidden items-center gap-2 rounded-xl border border-ink-100 bg-white px-2.5 py-1.5 transition hover:border-ink-200 sm:flex">
                  <span className="grid h-7 w-7 place-items-center rounded-lg bg-ink-900 text-[11px] font-bold text-white">{session.user.fullName.slice(0, 1).toUpperCase()}</span>
                  <span className="max-w-[120px] truncate text-xs font-bold text-ink-800">{session.user.fullName}</span>
                </Link>
                <button className="rounded-xl p-2 text-ink-400 transition hover:bg-white hover:text-coral" onClick={() => { logout(); navigate('/'); }} aria-label="Çıkış yap"><LogOut className="h-[18px] w-[18px]" /></button>
              </>
            ) : (
              <div className="hidden items-center gap-2 sm:flex">
                <Link to="/giris" className={registrationOpen ? 'btn-ghost px-3 py-2' : 'btn-primary px-4 py-2'}>Giriş</Link>
                {registrationOpen && <Link to="/kayit" className="btn-primary px-4 py-2">Kayıt Ol</Link>}
              </div>
            )}
            <button className="rounded-xl p-2 text-ink-600 hover:bg-white lg:hidden" onClick={() => setOpen((v) => !v)} aria-label="Menü" aria-expanded={open}>{open ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}</button>
          </div>
        </div>
        {open && (
          <nav className="border-t border-ink-100 bg-white px-4 py-3 lg:hidden">
            <div className="flex flex-col gap-1">
              <NavLink to="/ilanlar" className={mobileLink}>İlanlar</NavLink>
              {session && [...userLinks, { to: '/panel/profil', label: 'Profil', icon: UserRound }, ...(canManage ? adminLinks : [])].map((l) => <NavLink key={l.to} to={l.to} end={l.end} className={mobileLink}>{l.label}</NavLink>)}
              {!session && <><NavLink to="/giris" className={mobileLink}>Giriş</NavLink>{registrationOpen && <NavLink to="/kayit" className={mobileLink}>Kayıt Ol</NavLink>}</>}
              {session && <button className="flex items-center gap-2 rounded-xl px-3 py-2.5 text-sm font-semibold text-red-600" onClick={() => { logout(); navigate('/'); }}><LogOut className="h-4 w-4" />Çıkış Yap</button>}
            </div>
          </nav>
        )}
      </header>
      <main id="icerik" tabIndex={-1} className="focus-visible:ring-0 focus-visible:ring-offset-0 mx-auto w-full max-w-7xl flex-1 px-4 py-8 sm:px-6 sm:py-10"><Suspense fallback={<Spinner />}><Outlet /></Suspense></main>
      <footer className="mt-20 border-t border-ink-100 bg-white">
        <div className="mx-auto grid max-w-7xl gap-8 px-4 py-10 sm:grid-cols-2 sm:px-6 lg:grid-cols-4">
          <div className="space-y-3"><Brand /><p className="max-w-xs text-sm leading-relaxed text-ink-400">Kaybettiyseniz arayın, bulduysanız bildirin.</p></div>
          <div><p className="text-[11px] font-extrabold uppercase tracking-[0.16em] text-ink-400">Keşfet</p><div className="mt-3 flex flex-col gap-2 text-sm text-ink-500"><Link to="/ilanlar?type=LOST" className="hover:text-ink-900">Kayıp ilanları</Link><Link to="/ilanlar?type=FOUND" className="hover:text-ink-900">Buluntu ilanları</Link><Link to="/ilanlar" className="hover:text-ink-900">Tüm ilanlar</Link></div></div>
          <div><p className="text-[11px] font-extrabold uppercase tracking-[0.16em] text-ink-400">Hesap</p><div className="mt-3 flex flex-col gap-2 text-sm text-ink-500"><Link to="/giris" className="hover:text-ink-900">Giriş yap</Link>{registrationOpen && <Link to="/kayit" className="hover:text-ink-900">Kayıt ol</Link>}<Link to="/panel" className="hover:text-ink-900">Kullanıcı paneli</Link></div></div>
          <div><p className="text-[11px] font-extrabold uppercase tracking-[0.16em] text-ink-400">Güven</p><p className="mt-3 text-sm leading-relaxed text-ink-400">Eşleşme puanı sahiplik kanıtı değildir. Sahipliğe kurum yetkilisi veya eşyayı bulan kişi karar verir; ad, telefon ve e-posta paylaşılmaz.</p><div className="mt-3 flex flex-col gap-2 text-sm text-ink-500"><Link to="/yardim" className="hover:text-ink-900">Sık sorulan sorular</Link><Link to="/kvkk" className="hover:text-ink-900">Kişisel verilerin korunması</Link></div></div>
        </div>
        <div className="border-t border-ink-100 py-5 text-center text-xs text-ink-400">FYNORA · Kayıp ve buluntu yönetimi</div>
      </footer>
    </div>
  );
}
