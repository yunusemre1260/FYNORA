import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { dataController } from '../config/site';
import { PageHeader } from '../components/ui';

function Section({ title, children }: { title: string; children: ReactNode }) {
  return <section><h2 className="font-display text-xl font-semibold text-ink-900">{title}</h2><div className="mt-2 space-y-2 text-sm leading-relaxed text-ink-600">{children}</div></section>;
}

export function PrivacyPage() {
  const ready = Boolean(dataController.name && dataController.contactEmail);
  return (
    <div className="mx-auto max-w-3xl animate-rise">
      <PageHeader eyebrow="Gizlilik" title="Kişisel verilerin korunması" description="6698 sayılı Kanun'un 10. maddesi kapsamında aydınlatma metni." />
      <div className="card space-y-7 p-6 sm:p-9">
        {!ready && <p role="note" className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">Bu metin taslaktır: veri sorumlusunun adı ve iletişim adresi henüz eklenmedi. FYNORA şu an deneme aşamasındadır; lütfen gerçek ve hassas bilgilerinizi girmeyin.</p>}
        <Section title="Veri sorumlusu"><p>{ready ? <>{dataController.name} · <a className="link" href={`mailto:${dataController.contactEmail}`}>{dataController.contactEmail}</a></> : 'Henüz belirtilmedi.'}</p></Section>
        <Section title="Hangi verileri işliyoruz?">
          <ul className="list-disc space-y-1.5 pl-5">
            <li><b>Hesap:</b> ad soyad, e-posta ve şifrenizin geri çevrilemeyen özeti.</li>
            <li><b>İlan:</b> başlık, açıklama, konum, tarih, fotoğraf ve ayırt edici özellikler.</li>
            <li><b>Sahiplik talebi:</b> açıklamanız, doğrulama bilgileriniz ve kanıtlarınız.</li>
            <li><b>Teslim:</b> teslimi yapan ve alan kişi, tarih ve onay kodu.</li>
            <li><b>Güvenlik:</b> şifre denemelerini sınırlamak için IP adresiniz kısa süreyle bellekte tutulur.</li>
          </ul>
        </Section>
        <Section title="Neden işliyoruz?"><p>Hesabınızı açmak, ilanınızı yayımlamak, benzer ilanları eşleştirmek, eşyanın gerçek sahibini doğrulamak, teslimi kayıt altına almak ve hesabınızın güvenliğini sağlamak için.</p></Section>
        <Section title="Hukuki sebep ve toplama yöntemi"><p>Verileriniz sitedeki formlar aracılığıyla elektronik ortamda toplanır. İşleme; hizmetin sunulması için bir sözleşmenin kurulması ve ifası, bir hakkın tesisi ve korunması ile temel haklarınıza zarar vermemek kaydıyla meşru menfaat sebeplerine dayanır (Kanun m. 5/2-c, e, f).</p></Section>
        <Section title="Kimler görebilir?">
          <p><b>Herkes:</b> yayındaki ilanın başlığı, açıklaması, konumu, tarihi ve fotoğrafları. Adınız ve e-postanız ilanda gösterilmez.</p>
          <p><b>Yalnızca siz ve yetkili yönetici:</b> ayırt edici özellikler, doğrulama bilgileri ve kanıtlar.</p>
          <p><b>Hizmet sağlayıcılar:</b> site Vercel, sunucu ve veritabanı Railway altyapısında çalışır. Şifre yenileme, doğrulama ve bildirim e-postaları Brevo ile gönderilir; bunun için adınız ve e-postanız Brevo'ya iletilir. Bu sunucular yurt dışındadır.</p>
          <p>Yüklediğiniz fotoğraflardaki konum ve cihaz bilgisi kaydedilmeden önce otomatik silinir.</p>
        </Section>
        <Section title="Haklarınız"><p>Kanun'un 11. maddesine göre verilerinizin işlenip işlenmediğini öğrenme, bilgi isteme, düzeltilmesini veya silinmesini isteme, itiraz etme ve zararınızın giderilmesini talep etme haklarına sahipsiniz. {ready ? 'Başvurularınızı yukarıdaki adrese iletebilirsiniz.' : 'Başvuru adresi eklendiğinde burada yer alacaktır.'}</p></Section>
      </div>
    </div>
  );
}

const faq: { q: string; a: ReactNode }[] = [
  { q: 'Bir eşya buldum. Ne yapmalıyım?', a: <>Eşyayı bulunduğunuz kurumun güvenlik veya kayıp eşya birimine teslim edin, ardından <Link className="link" to="/panel/ilan/yeni?type=FOUND">buluntu ilanı</Link> oluşturun. Para, ziynet gibi değerli eşyalarda kolluk kuvvetlerine bildirim gerekebilir.</> },
  { q: 'İlanda neyi yazmamalıyım?', a: 'Kimlik, kart veya telefon numarası ve yalnızca sahibinin bilebileceği ayrıntıları herkese açık açıklamaya yazmayın. Bu ayrıntılar için formdaki gizli alanı kullanın.' },
  { q: 'Kimlik veya banka kartı bulduysam fotoğrafını çekebilir miyim?', a: 'Kişinin adı, numarası ve yüzü görünmesin. Yalnızca kartın türünü ve bulunduğu yeri paylaşmanız yeterlidir.' },
  { q: 'Eşyamın bulunduğunu nasıl anlarım?', a: 'Kayıp ilanı açtığınızda sistem buluntu ilanlarını tarar ve benzer bir ilan çıkarsa sitedeki bildirimlerinize yazar ve size e-posta gönderir. E-posta alabilmek için adresinizi bir kez doğrulamanız gerekir; e-postaları Profil sayfasından kapatabilirsiniz.' },
  { q: 'Eşleşme puanı eşyanın benim olduğunu gösterir mi?', a: 'Hayır. Puan yalnızca iki ilanın benzerliğini gösterir. Sahipliğe kurum yöneticisi, verdiğiniz bilgilere bakarak karar verir.' },
  { q: 'Talebim onaylandı. Eşyayı nasıl alırım?', a: 'Talep sayfanızda teslim noktası yazar. Giderken kimliğinizi yanınızda götürün; teslim sırasında tutanak imzalamanız istenebilir.' },
  { q: 'Şifremi unuttum. Ne yapmalıyım?', a: <><Link className="link" to="/sifremi-unuttum">Şifremi unuttum</Link> sayfasına e-postanızı yazın. Gelen bağlantı 2 dakika geçerlidir, hemen açın; görünmüyorsa spam klasörüne bakın.</> },
  { q: 'İlanım neden incelemede?', a: 'Çok kısa, bağlantı içeren veya telefon, e-posta, kimlik numarası gibi bilgiler taşıyan ilanlar yayımlanmadan önce yöneticiye gider.' },
];

export function HelpPage() {
  return (
    <div className="mx-auto max-w-3xl animate-rise">
      <PageHeader eyebrow="Yardım" title="Sık sorulan sorular" description="Kayıp, buluntu ve teslim süreciyle ilgili kısa cevaplar." />
      <div className="card divide-y divide-ink-100">
        {faq.map((item) => (
          <details key={item.q} className="group p-5 sm:px-7">
            <summary className="cursor-pointer list-none font-semibold text-ink-900 marker:hidden"><span className="flex items-center justify-between gap-4">{item.q}<span aria-hidden="true" className="text-xl leading-none text-brand-700 transition-transform group-open:rotate-45">+</span></span></summary>
            <p className="mt-3 text-sm leading-relaxed text-ink-600">{item.a}</p>
          </details>
        ))}
      </div>
    </div>
  );
}
