import { askConfirm } from './ConfirmDialog';
import { useCallback, useEffect, useState } from 'react';
import { CalendarClock, CheckCircle2, Hand, KeyRound, MapPin, ShieldCheck, TriangleAlert, XCircle } from 'lucide-react';
import { claimApi } from '../services/endpoints';
import { errorMessage } from '../services/api';
import type { DirectInfo, FinderClaim, HandoverMode, Meeting, MyClaimDetail, ReportPayload } from '../types/api';
import { badgeForClaimStatus, formatDate, fromLocalInput, toLocalInput } from '../utils/format';
import { ErrorBox, Field, Spinner } from './ui';

/** Sunucudaki liste ve sınırlarla aynıdır (DirectClaimService, DirectHandoverRules). */
const MEETING_PLACES = ['Kütüphane girişi', 'Yemekhane girişi', 'Kantin', 'Öğrenci işleri önü', 'Güvenlik noktası', 'Kampüs ana girişi'];
const RESTRICTED = ['kimlik', 'belge', 'kart', 'takı'];
export const cannotHandOver = (...categoryNames: (string | undefined)[]) =>
  categoryNames.some((name) => RESTRICTED.some((word) => name?.toLocaleLowerCase('tr').includes(word)));

export const handoverModeLabel: Record<HandoverMode, string> = { SECURITY_DESK: 'Güvenliğe bıraktım', IN_PERSON: 'Bende, elden vereceğim' };
const finderStatusLabel = { PENDING: 'Kararınızı bekliyor', APPROVED: 'Kabul ettiniz', REJECTED: 'Kabul edilmedi', CANCELLED: 'Geri çekildi', COMPLETED: 'Teslim edildi' };

export function handoverErrors(form: ReportPayload, restricted: boolean): Record<string, string> {
  const errs: Record<string, string> = {};
  if (!form.handoverMode) errs.handoverMode = 'Eşyanın nerede olduğunu seçin.';
  if (form.handoverMode === 'IN_PERSON' && restricted) errs.handoverMode = 'Kimlik, kart, belge ve takı elden verilemez.';
  if (form.handoverMode === 'IN_PERSON' && !restricted && !form.noValuables) errs.noValuables = 'Devam etmek için bu kutuyu işaretleyin.';
  if (form.handoverMode === 'SECURITY_DESK' && !form.dropOffPlace?.trim()) errs.dropOffPlace = 'Eşyayı nereye bıraktığınızı yazın.';
  if (form.handoverMode && !form.ownerQuestion?.trim()) errs.ownerQuestion = 'Gizli soruyu yazın.';
  return errs;
}

const FieldError = ({ text }: { text?: string }) => text ? <p role="alert" className="mt-1.5 text-xs font-medium text-red-600">{text}</p> : null;

/** İlan formunda: eşya şimdi nerede ve gerçek sahibi nasıl anlaşılacak? */
export function HandoverPlanFields({ form, update, restricted, errors }: { form: ReportPayload; update: (patch: Partial<ReportPayload>) => void; restricted: boolean; errors: Record<string, string> }) {
  const options = [
    { mode: 'SECURITY_DESK' as const, icon: ShieldCheck, text: 'Sahibi eşyayı oradan alır. En güvenli yol budur.', disabled: false },
    { mode: 'IN_PERSON' as const, icon: Hand, text: restricted ? 'Kimlik, kart, belge ve takı elden verilemez.' : 'Kampüste kalabalık bir yerde buluşup verirsiniz.', disabled: restricted },
  ];
  return (
    <div className="space-y-5 border-t border-ink-100 pt-5">
      <fieldset>
        <legend className="label">Eşya şimdi nerede?</legend>
        <div className="grid gap-3 sm:grid-cols-2">
          {options.map(({ mode, icon: Icon, text, disabled }) => (
            <label key={mode} className={`flex gap-3 rounded-xl border px-4 py-3.5 transition focus-within:ring-4 focus-within:ring-brand-100 ${disabled ? 'cursor-not-allowed border-ink-100 bg-ink-50 text-ink-500' : form.handoverMode === mode ? 'cursor-pointer border-brand-600 bg-brand-50 text-brand-900' : 'cursor-pointer border-ink-200 bg-white text-ink-700 hover:bg-ink-50'}`}>
              <input type="radio" name="handoverMode" className="mt-1 h-4 w-4 shrink-0 accent-brand-700" disabled={disabled} checked={form.handoverMode === mode} onChange={() => update({ handoverMode: mode })} />
              <span><span className="flex items-center gap-2 text-sm font-semibold"><Icon className="h-4 w-4 shrink-0" aria-hidden="true" />{handoverModeLabel[mode]}</span><span className="mt-1 block text-xs leading-relaxed">{text}</span></span>
            </label>
          ))}
        </div>
        <FieldError text={errors.handoverMode} />
      </fieldset>
      <p className="flex gap-3 rounded-xl bg-amber-50 px-4 py-3 text-xs leading-relaxed text-amber-900"><TriangleAlert className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" /><span>Türk Medeni Kanunu'na göre okul gibi kamuya açık bir yerde bulunan eşya oradaki görevliye bırakılır; değeri yüksek eşya polise bildirilir. Emin değilseniz güvenliğe bırakın.</span></p>
      {form.handoverMode === 'SECURITY_DESK' && (
        <div>
          <Field label="Nereye bıraktınız?" error={errors.dropOffPlace}><input className="input" maxLength={200} placeholder="Örn. A Blok güvenlik masası" value={form.dropOffPlace ?? ''} onChange={(e) => update({ dropOffPlace: e.target.value })} /></Field>
          <p className="mt-1.5 text-xs text-ink-500">Bu yer ilanda görünmez. Yalnızca cevabını kabul ettiğiniz kişi görür.</p>
        </div>
      )}
      {form.handoverMode === 'IN_PERSON' && !restricted && (
        <div>
          <label className="flex cursor-pointer gap-3 text-sm leading-relaxed text-ink-700">
            <input type="checkbox" className="mt-1 h-4 w-4 shrink-0 accent-brand-700" checked={Boolean(form.noValuables)} onChange={(e) => update({ noValuables: e.target.checked })} />
            Eşyanın içinde kimlik, banka kartı, para veya değerli bir şey yok. Olsaydı güvenliğe veya polise verirdim.
          </label>
          <FieldError text={errors.noValuables} />
        </div>
      )}
      {form.handoverMode && (
        <div>
          <Field label="Yalnızca sahibinin bileceği bir soru" error={errors.ownerQuestion}><input className="input" maxLength={300} placeholder="Örn. Çantanın içinde ne vardı?" value={form.ownerQuestion ?? ''} onChange={(e) => update({ ownerQuestion: e.target.value })} /></Field>
          <p className="mt-1.5 text-xs text-ink-500">Soru ilanda görünür, gelen cevapları yalnızca siz okursunuz. Cevabı başlıkta, açıklamada veya fotoğrafta belli etmeyin.</p>
        </div>
      )}
    </div>
  );
}

/** İşlem sürerken düğmeleri kilitler, hatayı gösterir, bitince sayfayı tazeler. */
function useAction(reload: () => void) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const run = async (action: () => Promise<unknown>) => {
    setBusy(true); setError('');
    try { await action(); reload(); return true; } catch (e) { setError(errorMessage(e)); return false; } finally { setBusy(false); }
  };
  return { busy, error, run };
}

/** Yarın 12.30: formun boş açılmaması için makul bir başlangıç. */
const suggestedTime = () => { const d = new Date(); d.setDate(d.getDate() + 1); d.setHours(12, 30, 0, 0); return d.toISOString(); };

function MeetingForm({ claimId, busy, run, onDone }: { claimId: number; busy: boolean; run: (a: () => Promise<unknown>) => Promise<boolean>; onDone?: () => void }) {
  const [place, setPlace] = useState(MEETING_PLACES[0]);
  const [at, setAt] = useState(suggestedTime);
  return (
    <div className="space-y-3">
      <Field label="Buluşma yeri"><select className="input" value={place} onChange={(e) => setPlace(e.target.value)}>{MEETING_PLACES.map((p) => <option key={p}>{p}</option>)}</select></Field>
      <Field label="Gün ve saat"><input type="datetime-local" className="input" value={toLocalInput(at)} onChange={(e) => { if (e.target.value) setAt(fromLocalInput(e.target.value)); }} /></Field>
      <p className="text-xs text-ink-500">Önümüzdeki 14 gün içinde, 08.00 ile 20.00 arasında bir saat seçin.</p>
      <button type="button" className="btn-primary w-full" disabled={busy} onClick={async () => { if (await run(() => claimApi.proposeMeeting(claimId, { place, meetingAt: at }))) onDone?.(); }}>Bu yeri ve saati öner</button>
    </div>
  );
}

/** Buluşmayı ayarlama: iki taraf da aynı bölümü görür. */
function MeetingSection({ claimId, meeting, busy, run }: { claimId: number; meeting?: Meeting | null; busy: boolean; run: (a: () => Promise<unknown>) => Promise<boolean> }) {
  const [changing, setChanging] = useState(false);
  if (!meeting) return <div><h3 className="mb-3 font-semibold text-ink-900">Nerede ve ne zaman buluşalım?</h3><MeetingForm claimId={claimId} busy={busy} run={run} /></div>;
  return (
    <div className="space-y-3">
      <h3 className="font-semibold text-ink-900">{meeting.accepted ? 'Buluşma kesinleşti' : meeting.proposedByMe ? 'Öneriniz gönderildi, cevap bekleniyor' : 'Karşı taraf bunu önerdi'}</h3>
      <p className="flex items-center gap-2 text-sm font-medium text-ink-800"><MapPin className="h-4 w-4 shrink-0 text-brand-600" aria-hidden="true" />{meeting.place}</p>
      <p className="flex items-center gap-2 text-sm font-medium text-ink-800"><CalendarClock className="h-4 w-4 shrink-0 text-brand-600" aria-hidden="true" />{formatDate(meeting.meetingAt)}</p>
      {!meeting.accepted && !meeting.proposedByMe && !changing && <button type="button" className="btn-primary w-full" disabled={busy} onClick={() => run(() => claimApi.acceptMeeting(claimId, { place: meeting.place, meetingAt: meeting.meetingAt }))}><CheckCircle2 className="h-4 w-4" />Kabul et</button>}
      {changing
        ? <><MeetingForm claimId={claimId} busy={busy} run={run} onDone={() => setChanging(false)} /><button type="button" className="btn-ghost w-full" onClick={() => setChanging(false)}>Vazgeç</button></>
        : <button type="button" className="btn-outline w-full" onClick={() => setChanging(true)}>Başka yer veya saat öner</button>}
    </div>
  );
}

function ProblemBox({ claimId, reported, reload }: { claimId: number; reported: boolean; reload: () => void }) {
  const { busy, error, run } = useAction(reload);
  const [open, setOpen] = useState(false);
  const [note, setNote] = useState('');
  if (reported && !open) return <p className="text-xs leading-relaxed text-ink-500">Sorununuz yöneticiye iletildi. <button type="button" className="link underline" onClick={() => setOpen(true)}>Yeniden yaz</button></p>;
  if (!open) return <button type="button" className="btn-ghost w-full text-sm" onClick={() => setOpen(true)}><TriangleAlert className="h-4 w-4" />Sorun bildir</button>;
  return (
    <div className="space-y-3">
      {error && <ErrorBox message={error} />}
      <Field label="Ne oldu?"><textarea className="input min-h-20" maxLength={500} placeholder="Örn. Buluşmaya gelmedi." value={note} onChange={(e) => setNote(e.target.value)} /></Field>
      <div className="flex gap-2"><button type="button" className="btn-primary" disabled={busy || !note.trim()} onClick={async () => { if (await run(() => claimApi.reportProblem(claimId, note.trim()))) { setOpen(false); setNote(''); } }}>Yöneticiye gönder</button><button type="button" className="btn-ghost" onClick={() => setOpen(false)}>Vazgeç</button></div>
    </div>
  );
}

function FinderClaimCard({ claim, number, mode, reload }: { claim: FinderClaim; number: number; mode: HandoverMode; reload: () => void }) {
  const { busy, error, run } = useAction(reload);
  const [code, setCode] = useState('');
  return (
    <li className="rounded-2xl border border-ink-100 p-5">
      <div className="flex flex-wrap items-center justify-between gap-2"><h3 className="font-semibold text-ink-900">{number}. cevap</h3><span className={`badge ${badgeForClaimStatus(claim.status)}`}>{finderStatusLabel[claim.status]}</span></div>
      <p className="mt-0.5 text-xs text-ink-500">{formatDate(claim.createdAt)}</p>
      {error && <div className="mt-3"><ErrorBox message={error} /></div>}
      {claim.answer && (
        <dl className="mt-4 space-y-3 text-sm">
          <div className="rounded-xl bg-sand-50 p-3"><dt className="text-xs text-ink-500">Sorunuza cevabı</dt><dd className="mt-1 whitespace-pre-line break-words font-semibold text-ink-900">{claim.answer}</dd></div>
          <div><dt className="text-xs text-ink-500">Nerede ve ne zaman kaybetmiş</dt><dd className="mt-1 whitespace-pre-line break-words text-ink-800">{claim.lostInfo}</dd></div>
        </dl>
      )}
      {claim.status === 'PENDING' && (
        <div className="mt-4">
          <p className="mb-3 text-sm text-ink-600">Cevap doğru mu? Emin değilseniz kabul etmeyin.</p>
          <div className="flex flex-wrap gap-2">
            <button type="button" className="btn-primary" disabled={busy} onClick={async () => { if (await askConfirm('Eşyanın sahibi bu kişi mi? Kabul edince diğer cevaplar kapanır.')) run(() => claimApi.finderAccept(claim.id)); }}><CheckCircle2 className="h-4 w-4" />Evet, onun</button>
            <button type="button" className="btn-outline" disabled={busy} onClick={async () => { if (await askConfirm('Bu cevap reddedilsin mi? Aynı kişi bu ilana yeniden cevap yazamaz.')) run(() => claimApi.finderReject(claim.id)); }}><XCircle className="h-4 w-4" />Cevap yanlış</button>
          </div>
        </div>
      )}
      {claim.status === 'APPROVED' && (
        <div className="mt-5 space-y-5 border-t border-ink-100 pt-5">
          {mode === 'IN_PERSON' ? <MeetingSection claimId={claim.id} meeting={claim.meeting} busy={busy} run={run} /> : <p className="text-sm leading-relaxed text-ink-600">Eşyayı bıraktığınız yer sahibine gösterildi. Teslim aldığını bildirince ilan kapanır; sizin bir şey yapmanız gerekmiyor.</p>}
          {claim.meeting?.accepted && (
            <form className="rounded-xl bg-brand-50 p-4" onSubmit={(e) => { e.preventDefault(); run(() => claimApi.finderComplete(claim.id, code)); }}>
              <Field label="Eşya sahibinin söylediği 4 rakam"><input className="input font-mono text-lg tracking-[0.4em]" inputMode="numeric" autoComplete="off" maxLength={4} value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} /></Field>
              <p className="mt-1.5 text-xs text-brand-900">Kodu alıp girmeden eşyayı vermeyin.</p>
              <button className="btn-primary mt-3 w-full" disabled={busy || code.length !== 4}><KeyRound className="h-4 w-4" />Eşyayı teslim ettim</button>
            </form>
          )}
          <button type="button" className="btn-ghost w-full text-sm" disabled={busy} onClick={async () => { if (await askConfirm('Kabul geri alınsın mı? Bu kişinin talebi kapanır, diğer cevaplar yeniden açılır.')) run(() => claimApi.finderRevoke(claim.id)); }}>Gelmedi veya yanlış kişi: kabulü geri al</button>
        </div>
      )}
      {claim.status !== 'REJECTED' && <div className="mt-4 border-t border-ink-100 pt-4"><ProblemBox claimId={claim.id} reported={claim.problemReported} reload={reload} /></div>}
    </li>
  );
}

/** Buluşma olmadıysa veya sahibi çıkmadıysa: eşya görevliye bırakılır, sahibi oradan alır. */
function DropOffBox({ reportId, onDone }: { reportId: number; onDone: () => void }) {
  const { busy, error, run } = useAction(onDone);
  const [open, setOpen] = useState(false);
  const [place, setPlace] = useState('');
  if (!open) return (
    <div>
      <p className="text-sm leading-relaxed text-ink-600">Buluşamadınız mı veya sahibi çıkmadı mı? Eşyayı güvenliğe bırakabilirsiniz.</p>
      <button type="button" className="btn-outline mt-3 w-full" onClick={() => setOpen(true)}><ShieldCheck className="h-4 w-4" />Buluşamadık, güvenliğe bıraktım</button>
    </div>
  );
  return (
    <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); run(() => claimApi.dropOff(reportId, place.trim())); }}>
      {error && <ErrorBox message={error} />}
      <Field label="Nereye bıraktınız?"><input className="input" maxLength={200} placeholder="Örn. A Blok güvenlik masası" value={place} onChange={(e) => setPlace(e.target.value)} /></Field>
      <p className="text-xs leading-relaxed text-ink-500">Önce eşyayı görevliye teslim edin, sonra kaydedin. Yeri yalnızca cevabını kabul ettiğiniz kişi görür; varsa buluşmanız iptal olur, ilan açık kalır.</p>
      <div className="flex gap-2"><button className="btn-primary" disabled={busy || !place.trim()}>Kaydet</button><button type="button" className="btn-ghost" onClick={() => setOpen(false)}>Vazgeç</button></div>
    </form>
  );
}

/** Bulan kişinin ilan sayfasında: gelen cevaplar ve teslim adımları. */
export function FinderClaims({ reportId, mode, question, open, onChange }: { reportId: number; mode: HandoverMode; question?: string | null; open?: boolean; onChange: () => void }) {
  const [claims, setClaims] = useState<FinderClaim[] | null>(null);
  const [error, setError] = useState('');
  const load = useCallback(() => { claimApi.forMyReport(reportId).then(setClaims).catch((e) => setError(errorMessage(e))); }, [reportId]);
  useEffect(() => { load(); }, [load]);
  return (
    <section className="card p-6" aria-labelledby="gelen-cevaplar">
      <h2 id="gelen-cevaplar" className="font-display text-xl font-semibold">Gelen cevaplar</h2>
      <p className="mt-1 text-sm text-ink-600">Sorunuz: <b>{question}</b></p>
      {error && <div className="mt-4"><ErrorBox message={error} /></div>}
      {!claims ? !error && <Spinner /> : claims.length === 0
        ? <p className="mt-4 text-sm text-ink-500">Henüz cevap yok. Biri cevap yazınca bildirim ve e-posta alırsınız.</p>
        : <ul className="mt-4 space-y-4">{claims.map((claim, i) => <FinderClaimCard key={claim.id} claim={claim} number={i + 1} mode={mode} reload={() => { load(); onChange(); }} />)}</ul>}
      {open && mode === 'IN_PERSON' && <div className="mt-5 border-t border-ink-100 pt-5"><DropOffBox reportId={reportId} onDone={() => { load(); onChange(); }} /></div>}
    </section>
  );
}

/** Eşya sahibinin talep sayfasında: sıradaki adım. */
export function OwnerHandover({ claim, direct, reload }: { claim: MyClaimDetail; direct: DirectInfo; reload: () => void }) {
  const { busy, error, run } = useAction(reload);
  const inPerson = direct.mode === 'IN_PERSON';
  const received = async () => { if (await askConfirm('Eşyayı teslim aldınız mı? İlan kapanır ve bu işlem geri alınamaz.')) run(() => claimApi.received(claim.id)); };
  if (claim.status === 'CANCELLED') return null;
  return (
    <div className="card space-y-5 p-6">
      {error && <ErrorBox message={error} />}
      {claim.status === 'PENDING' && <div><h2 className="font-display text-lg font-semibold">Cevabınız okunuyor</h2><p className="mt-2 text-sm leading-relaxed text-ink-600">Eşyayı bulan kişi cevabınıza bakıp karar verecek. Kararını bildirim ve e-postayla öğrenirsiniz.</p></div>}
      {claim.status === 'REJECTED' && <div><h2 className="font-display text-lg font-semibold">Cevabınız kabul edilmedi</h2><p className="mt-2 text-sm leading-relaxed text-ink-600">Eşyanın size ait olduğundan eminseniz sorun bildirin; yönetici inceler.</p></div>}
      {claim.status === 'APPROVED' && !inPerson && (
        <div>
          <h2 className="font-display text-lg font-semibold">Eşyanızı buradan alın</h2>
          <p className="mt-3 flex items-center gap-2 font-semibold text-ink-900"><MapPin className="h-5 w-5 shrink-0 text-brand-600" aria-hidden="true" />{direct.dropOffPlace}</p>
          <p className="mt-2 text-sm leading-relaxed text-ink-600">Görevliye eşyayı tarif edin; kimliğiniz yanınızda olsun.</p>
          <button type="button" className="btn-primary mt-4 w-full" disabled={busy} onClick={received}><CheckCircle2 className="h-4 w-4" />Teslim aldım</button>
        </div>
      )}
      {claim.status === 'APPROVED' && inPerson && (
        <>
          <MeetingSection claimId={claim.id} meeting={direct.meeting} busy={busy} run={run} />
          {direct.meeting?.code && (
            <div className="rounded-xl bg-brand-50 p-4 text-center">
              <p className="text-sm font-semibold text-brand-900">Teslim kodunuz</p>
              <p className="mt-1 font-mono text-4xl font-bold tracking-[0.25em] text-brand-900">{direct.meeting.code}</p>
              <p className="mt-2 text-xs leading-relaxed text-brand-900">Eşyanızı görüp kontrol ettikten sonra karşı tarafa söyleyin.</p>
              <button type="button" className="link mt-3 text-sm underline" disabled={busy} onClick={received}>Eşyayı aldım ama kod girilmedi</button>
            </div>
          )}
        </>
      )}
      <ProblemBox claimId={claim.id} reported={direct.problemReported} reload={reload} />
    </div>
  );
}
