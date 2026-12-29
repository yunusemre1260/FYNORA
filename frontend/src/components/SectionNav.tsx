import { useEffect, useLayoutEffect, useRef, useState, type MouseEvent } from 'react';

export interface PageSection { id: string; label: string }

/** Sayfa içi bölüm menüsü: tıklanınca bölüme kayar, sayfa kaydırıldıkça bulunulan bölümü işaretler. */
export default function SectionNav({ sections }: { sections: PageSection[] }) {
  const [active, setActive] = useState(sections[0].id);
  const [pill, setPill] = useState({ left: 0, width: 0 });
  const bar = useRef<HTMLDivElement>(null);
  // Tıklamayla kayarken aradaki bölümler sırayla işaretlenmesin diye hedef, kayma bitene kadar tutulur.
  const target = useRef<string | null>(null);

  useEffect(() => {
    let timer = 0;
    const update = () => {
      if (target.current) return;
      const atEnd = window.scrollY > 0 && window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 4;
      const line = window.innerHeight * 0.4;
      const passed = sections.filter((s) => (document.getElementById(s.id)?.getBoundingClientRect().top ?? Infinity) <= line);
      setActive((atEnd ? sections[sections.length - 1] : passed[passed.length - 1] ?? sections[0]).id);
    };
    const release = () => { target.current = null; };
    const onScroll = () => {
      window.clearTimeout(timer);
      timer = window.setTimeout(release, 150);
      update();
    };
    // Kullanıcı kendi kaydırmaya başlarsa hedefi bırak.
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('wheel', release, { passive: true });
    window.addEventListener('touchstart', release, { passive: true });
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener('scroll', onScroll);
      window.removeEventListener('wheel', release);
      window.removeEventListener('touchstart', release);
    };
  }, [sections]);

  useLayoutEffect(() => {
    const place = () => {
      const link = bar.current?.querySelector<HTMLElement>(`[data-section="${active}"]`);
      if (link) setPill({ left: link.offsetLeft, width: link.offsetWidth });
    };
    place();
    void document.fonts?.ready.then(place);
    window.addEventListener('resize', place);
    return () => window.removeEventListener('resize', place);
  }, [active]);

  const go = (event: MouseEvent, id: string) => {
    event.preventDefault();
    const section = document.getElementById(id);
    if (!section) return;
    target.current = id;
    setActive(id);
    section.scrollIntoView({ block: 'start' });
    section.focus({ preventScroll: true });
  };

  return (
    <nav aria-label="Sayfa bölümleri" className="sticky top-[4.5rem] z-20 flex justify-center">
      <div ref={bar} className="relative flex max-w-full overflow-x-auto rounded-full border border-ink-100 bg-white/90 p-1 shadow-card backdrop-blur-xl">
        <span aria-hidden="true" className="absolute inset-y-1 rounded-full bg-ink-900 transition-[left,width] duration-500 ease-spring" style={pill} />
        {sections.map((s) => (
          <a key={s.id} href={`#${s.id}`} data-section={s.id} aria-current={active === s.id ? 'location' : undefined} onClick={(e) => go(e, s.id)}
            className={`relative whitespace-nowrap rounded-full px-2.5 py-2 text-xs font-semibold transition-colors duration-300 sm:px-5 sm:text-sm ${active === s.id ? 'text-white' : 'text-ink-500 hover:text-ink-900'}`}>{s.label}</a>
        ))}
      </div>
    </nav>
  );
}
