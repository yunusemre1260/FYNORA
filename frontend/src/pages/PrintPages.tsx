import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import QRCode from 'qrcode';
import { ChevronLeft, Printer } from 'lucide-react';
import { claimApi, institutionApi, reportApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { AdminClaimDetail, InstitutionOption, MyReportDetail } from '../types/api';
import { formatDate, formatDay } from '../utils/format';
import { ErrorBox, Field, Spinner } from '../components/ui';

/** Teslim tutanağı: iki nüsha yazdırılıp taraflarca imzalanır. */
export function HandoverSlipPage() {
  const { id } = useParams();
  const [claim, setClaim] = useState<AdminClaimDetail | null>(null);
  const [report, setReport] = useState<MyReportDetail | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    claimApi.adminDetail(Number(id)).then(async (c) => { setReport(await reportApi.adminDetail(c.reportId)); setClaim(c); }).catch((e) => setError(errorMessage(e)));
  }, [id]);
  if (error) return <ErrorBox message={error} />;
  if (!claim || !report) return <Spinner />;
  const r = report.details;
  const rows = [
    ['Kurum', claim.institutionName ?? '—'], ['İlan no', `#${claim.reportId}`], ['Talep no', `#${claim.id}`],
    ['Eşya', r.title], ['Kategori', `${r.categoryName}${r.subCategoryName ? ` / ${r.subCategoryName}` : ''}`],
    ['Marka / model / renk', [r.brand, r.model, r.color].filter(Boolean).join(' / ') || '—'],
    ['Bulunduğu yer ve tarih', `${r.location} · ${formatDay(r.incidentAt)}`],
    ['Teslim alan', claim.claimantFullName],
    ['Teslim tarihi', claim.handover?.handedOverAt ? formatDate(claim.handover.handedOverAt) : ''],
    ['Onay kodu', claim.handover?.confirmationCode ?? ''],
  ];
  return (
    <div className="mx-auto max-w-3xl">
      <div className="mb-5 flex items-center justify-between gap-3 print:hidden">
        <Link to={`/yonetim/talepler/${claim.id}`} className="text-sm text-ink-500 hover:text-ink-900"><ChevronLeft className="mr-1 inline h-4 w-4" />Talebe dön</Link>
        <button className="btn-primary" onClick={() => window.print()}><Printer className="h-4 w-4" />Yazdır</button>
      </div>
      <article className="print-sheet rounded-2xl border border-ink-200 bg-white p-8 text-ink-900">
        <h1 className="text-center font-display text-2xl font-semibold">Buluntu Eşya Teslim Tutanağı</h1>
        <table className="mt-6 w-full border-collapse text-sm"><tbody>
          {rows.map(([k, v]) => <tr key={k}><th scope="row" className="w-2/5 border border-ink-300 px-3 py-2 text-left font-semibold">{k}</th><td className="border border-ink-300 px-3 py-2">{v || ' '}</td></tr>)}
          {['Gösterilen kimlik türü', 'Telefon'].map((k) => <tr key={k}><th scope="row" className="border border-ink-300 px-3 py-2 text-left font-semibold">{k}</th><td className="border border-ink-300 px-3 py-2">&nbsp;</td></tr>)}
        </tbody></table>
        <p className="mt-5 text-sm leading-relaxed">Yukarıda bilgileri yazılı eşyayı eksiksiz teslim aldım. Eşyanın bana ait olduğunu beyan ederim.</p>
        <div className="mt-12 grid grid-cols-2 gap-12 text-center text-sm">
          {['Teslim alan', 'Teslim eden görevli'].map((k) => <div key={k}><p className="font-semibold">{k}</p><p className="mt-14 border-t border-ink-400 pt-2 text-xs">Ad soyad, tarih, imza</p></div>)}
        </div>
      </article>
    </div>
  );
}

/** Kampüse asılacak QR kodlu afiş; kod ilgili kurum seçili olarak ilan formunu açar. */
export function PosterPage() {
  const [items, setItems] = useState<InstitutionOption[]>([]);
  const [selected, setSelected] = useState('');
  const [codes, setCodes] = useState<{ lost: string; found: string } | null>(null);
  const [error, setError] = useState('');
  useEffect(() => { institutionApi.list().then((list) => { setItems(list); if (list.length) setSelected(String(list[0].id)); }).catch((e) => setError(errorMessage(e))); }, []);
  useEffect(() => {
    let active = true;
    const link = (type: string) => `${window.location.origin}/panel/ilan/yeni?type=${type}${selected ? `&kurum=${selected}` : ''}`;
    const draw = (type: string) => QRCode.toDataURL(link(type), { width: 560, margin: 4, errorCorrectionLevel: 'M' });
    Promise.all([draw('LOST'), draw('FOUND')]).then(([lost, found]) => { if (active) setCodes({ lost, found }); }).catch((e) => setError(errorMessage(e)));
    return () => { active = false; };
  }, [selected]);
  const name = items.find((i) => String(i.id) === selected)?.name;
  return (
    <div className="mx-auto max-w-3xl">
      <div className="card mb-5 flex flex-col gap-3 p-5 sm:flex-row sm:items-end print:hidden">
        <div className="flex-1"><Field label="Afişin kurumu"><select className="input" value={selected} onChange={(e) => setSelected(e.target.value)}>{items.length === 0 && <option value="">Kurum yok</option>}{items.map((i) => <option key={i.id} value={i.id}>{i.name}</option>)}</select></Field></div>
        <button className="btn-primary" onClick={() => window.print()}><Printer className="h-4 w-4" />Yazdır</button>
      </div>
      {error && <ErrorBox message={error} />}
      <article className="print-sheet rounded-2xl border border-ink-200 bg-white px-8 py-12 text-center text-ink-900">
        <p className="font-display text-3xl font-semibold">FYNORA</p>
        {name && <p className="mt-1 text-base font-semibold text-brand-700">{name}</p>}
        <h1 className="mt-8 font-display text-4xl font-semibold leading-tight sm:text-5xl">Bir şey mi kaybettin?<br />Bir şey mi buldun?</h1>
        <p className="mt-4 text-lg">Telefonunun kamerasını koda tut, ilanını oluştur.</p>
        {codes && <div className="mt-10 grid grid-cols-2 gap-6">
          {[['Kaybettim', codes.lost], ['Buldum', codes.found]].map(([label, src]) => <figure key={label}><img src={src} alt={`${label} ilanı için QR kod`} className="mx-auto w-full max-w-60" /><figcaption className="mt-3 text-2xl font-bold">{label}</figcaption></figure>)}
        </div>}
        <p className="mt-10 text-sm text-ink-600">{window.location.host}</p>
      </article>
    </div>
  );
}
