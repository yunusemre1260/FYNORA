import { useEffect, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { dataController, privacyNoticeVersion } from '../config/site';
import { getStoredSession } from '../services/api';
import { privacyApi } from '../services/endpoints';
import { PageHeader } from '../components/ui';

function Section({ title, children }: { title: string; children: ReactNode }) {
  return <section><h2 className="font-display text-xl font-semibold text-ink-900">{title}</h2><div className="mt-2 space-y-2 text-sm leading-relaxed text-ink-600">{children}</div></section>;
}

export function PrivacyPage() {
  // Girişli kullanıcının bu sürümü gördüğü kaydedilir; bu bir onay değildir ve başarısız olursa sayfa etkilenmez.
  useEffect(() => { if (getStoredSession()) privacyApi.noticeShown().catch(() => undefined); }, []);
  const ready = Boolean(dataController.name && dataController.contactEmail);
  return (
    <div className="mx-auto max-w-3xl animate-rise">
      <PageHeader eyebrow="Gizlilik" title="Kişisel verilerin korunması" description="6698 sayılı Kanun'un 10. maddesi kapsamında aydınlatma metni." />
      <div className="card space-y-7 p-6 sm:p-9">
        {!ready && <p role="note" className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">Bu metin taslaktır: veri sorumlusunun adı ve iletişim adresi henüz eklenmedi. FYNORA şu an deneme aşamasındadır; lütfen gerçek ve hassas bilgilerinizi girmeyin.</p>}
        <Section title="Veri sorumlusu"><p>{ready ? <>{dataController.name} · <a className="link" href={`mailto:${dataController.contactEmail}`}>{dataController.contactEmail}</a></> : 'Henüz belirtilmedi.'}</p></Section>
        <Section title="Hangi veriyi, neden ve hangi hukuki sebeple işliyoruz?">
          <ul className="list-disc space-y-2 pl-5">
            <li><b>Hesap</b> (ad soyad, e-posta, şifrenizin geri çevrilemeyen özeti): hesabınızı açmak ve oturumunuzu korumak için. Sebep: hizmet sözleşmesinin kurulması ve ifası (m. 5/2-c).</li>
            <li><b>İlan</b> (başlık, açıklama, konum, tarih, fotoğraf, ayırt edici özellikler): ilanı yayımlamak ve benzer ilanlarla karşılaştırmak için. Sebep: m. 5/2-c.</li>
            <li><b>Sahiplik talebi</b> (açıklama, doğrulama bilgileri, kanıtlar): eşyanın gerçek sahibini belirlemek için. Sebep: m. 5/2-c ve bir hakkın tesisi veya korunması (m. 5/2-e).</li>
            <li><b>Teslim</b> (teslim eden ve alan kişi, tarih, onay kodu; kurumsuz teslimde buluşma yeri ve saati ile bildirdiğiniz sorun): teslimi kanıtlayabilmek için. Sebep: m. 5/2-e.</li>
            <li><b>Bildirimler:</b> ilan ve taleplerinizdeki gelişmeleri haber vermek için. E-posta bildirimlerini profilinizden kapatabilirsiniz. Sebep: m. 5/2-c.</li>
            <li><b>İlan bildirimi</b> (bildirdiğiniz ilan, seçtiğiniz sebep ve tarih): yalan veya uygunsuz ilanları ve kötüye kullanımı önlemek için. Sebep: meşru menfaat (m. 5/2-f).</li>
            <li><b>Güvenlik</b> (kısa süre bellekte tutulan IP adresi, yönetici erişim kayıtları): hesapları ve kayıtları korumak için. Sebep: meşru menfaat (m. 5/2-f).</li>
          </ul>
          <p>Verileriniz sitedeki formlarla elektronik ortamda toplanır. T.C. kimlik numarası, adres, telefon veya doğum tarihi istemiyoruz. Şu an açık rızaya dayanan bir işlem yoktur; bu nedenle sizden açık rıza istenmez.</p>
        </Section>
        <Section title="Otomatik eşleştirme"><p>Sistem kayıp ve buluntu ilanlarını kategori, konum, tarih, marka, renk ve ayırt edici özelliklere bakarak karşılaştırır ve bir benzerlik puanı üretir. Puan tek başına sonuç doğurmaz; sahipliğe her zaman bir insan (kurum yetkilisi veya kurumsuz ilanda eşyayı bulan kişi) karar verir. Puana itiraz edebilirsiniz.</p></Section>
        <Section title="Kimler görebilir, kimlere aktarılır?">
          <p><b>Herkes:</b> yayındaki ilanın başlığı, açıklaması, konumu, tarihi, marka, renk ve modeli ile fotoğrafları. Adınız ve e-postanız ilanda gösterilmez.</p>
          <p><b>Yalnızca siz ve yetkili yönetici:</b> ayırt edici özellikler, doğrulama bilgileri ve kanıtlar. Bildirdiğiniz ilanın sahibi sizi görmez; adınızı yalnızca yetkili yönetici görür. Kurum yöneticisi yalnızca kendi kurumunun kayıtlarını görür.</p>
          <p><b>Eşyayı bulan kişi:</b> kurumu olmayan bir ilanda “Bu benim” derseniz gizli soruya verdiğiniz cevabı ve eşyayı nerede, ne zaman kaybettiğinizi okur. Buluşma yerini ve saatini iki taraf da görür. Adınız, e-postanız ve teslim kodunuz ona gösterilmez.</p>
          <p><b>Hizmet sağlayıcılar:</b> site Vercel, sunucu, veritabanı ve fotoğraflar Railway altyapısındadır. E-postalar Brevo ile gönderilir; bunun için adınız ve e-postanız Brevo'ya iletilir. Bu sunucular yurt dışındadır.</p>
          <p>Yüklediğiniz fotoğraflardaki konum ve cihaz bilgisi kaydedilmeden önce otomatik silinir.</p>
        </Section>
        <Section title="Ne kadar saklanır?">
          <p>Hesabınızı sildiğinizde profiliniz, ilanlarınız, fotoğraflarınız, talepleriniz, bildirimleriniz ve yaptığınız ilan bildirimleri silinir. Tamamlanmış bir teslim varsa teslim kaydı ve teslim alan kişinin adı, olası bir uyuşmazlık için erişimi sınırlandırılarak saklanır. KVKK başvurunuz ve işlem kayıtları da yasal yükümlülükler için bir süre tutulur.</p>
          <p>Yedeklerdeki kopyalar, eski yedekler yenileriyle değiştikçe yok olur. Açık hesaplardaki kayıtlar için kesin süreler hukuki değerlendirmeden sonra burada ilan edilecektir.</p>
        </Section>
        <Section title="Haklarınız ve başvuru">
          <p>Kanun'un 11. maddesine göre verilerinizin işlenip işlenmediğini, amacını ve aktarıldığı kişileri öğrenme; düzeltilmesini veya silinmesini ve bunun aktarılan taraflara bildirilmesini isteme; yalnızca otomatik analizle aleyhinize çıkan sonuca itiraz etme ve zararınızın giderilmesini talep etme haklarına sahipsiniz.</p>
          <p>Başvurunuzu <Link className="link underline" to="/panel/kvkk">KVKK Başvurularım</Link> sayfasından yapabilir, verilerinizi <Link className="link underline" to="/panel/profil">Profil</Link> sayfasından indirebilir veya hesabınızı oradan silebilirsiniz. {ready && 'Hesabınız yoksa yukarıdaki e-posta adresine yazabilirsiniz. '}Başvurular en geç 30 gün içinde yanıtlanır.</p>
        </Section>
        <p className="text-xs text-ink-500">Metin sürümü: {privacyNoticeVersion}</p>
      </div>
    </div>
  );
}

const faq: { q: string; a: ReactNode }[] = [
  { q: 'Bir eşya buldum. Ne yapmalıyım?', a: <>En doğrusu eşyayı güvenliğe bırakıp <Link className="link" to="/panel/ilan/yeni?type=FOUND">buluntu ilanı</Link> vermektir. Eşya sizde kalacaksa ilanda “Bende, elden vereceğim” seçeneğini kullanabilirsiniz. Kimlik, kart, para ve değerli eşyayı elden vermeyin; güvenliğe veya polise bırakın.</> },
  { q: 'Elden teslim nasıl oluyor?', a: 'İlana yalnızca sahibinin bileceği bir soru yazarsınız. Gelen cevabı doğru bulursanız kampüste kalabalık bir yer ve saat ayarlarsınız. Buluşunca sahibi ekranındaki 4 haneli kodu söyler, siz girersiniz ve ilan kapanır. Ad, telefon ve e-posta paylaşılmaz.' },
  { q: 'Buluşmaya gelmedi veya bir sorun çıktı. Ne yapmalıyım?', a: 'Bulan kişi eşyayı güvenliğe bırakıp “Buluşamadık, güvenliğe bıraktım” düğmesiyle yerini yazabilir; sahibi oradan alır. Yanlış kişiyi kabul ettiyse kararını geri alabilir. İki taraf da “Sorun bildir” düğmesiyle yöneticiye yazabilir. Kendinizi güvende hissetmezseniz buluşmaya gitmeyin, acil durumda 112’yi arayın.' },
  { q: 'İlanda neyi yazmamalıyım?', a: 'Kimlik, kart veya telefon numarası ve yalnızca sahibinin bilebileceği ayrıntıları herkese açık açıklamaya yazmayın. Bu ayrıntılar için formdaki gizli alanı kullanın.' },
  { q: 'Kimlik veya banka kartı bulduysam fotoğrafını çekebilir miyim?', a: 'Kişinin adı, numarası ve yüzü görünmesin. Yalnızca kartın türünü ve bulunduğu yeri paylaşmanız yeterlidir.' },
  { q: 'Eşyamın bulunduğunu nasıl anlarım?', a: 'Kayıp ilanı açtığınızda sistem buluntu ilanlarını tarar ve benzer bir ilan çıkarsa sitedeki bildirimlerinize yazar ve size e-posta gönderir. E-posta alabilmek için adresinizi bir kez doğrulamanız gerekir; e-postaları Profil sayfasından kapatabilirsiniz.' },
  { q: 'Eşleşme puanı eşyanın benim olduğunu gösterir mi?', a: 'Hayır. Puan yalnızca iki ilanın benzerliğini gösterir. Sahipliğe, verdiğiniz bilgilere bakarak kurum yöneticisi veya eşyayı bulan kişi karar verir.' },
  { q: 'Talebim onaylandı. Eşyayı nasıl alırım?', a: 'Talep sayfanızda eşyayı nereden alacağınız yazar veya buluşma yeri ve saatini oradan ayarlarsınız. Kurumdan ya da güvenlikten alacaksanız kimliğiniz yanınızda olsun.' },
  { q: 'Şifremi unuttum. Ne yapmalıyım?', a: <><Link className="link" to="/sifremi-unuttum">Şifremi unuttum</Link> sayfasına e-postanızı yazın. Gelen bağlantı 2 dakika geçerlidir, hemen açın; görünmüyorsa spam klasörüne bakın.</> },
  { q: 'Hesabımı veya verilerimi nasıl silerim?', a: <>Profil sayfasının altındaki “Hesabı sil” bölümünü kullanın. Verilerinizin dökümünü aynı sayfadan indirebilir, diğer talepleriniz için <Link className="link" to="/panel/kvkk">KVKK başvurusu</Link> yapabilirsiniz.</> },
  { q: 'İlanım neden incelemede?', a: 'Çok kısa, bağlantı içeren veya telefon, e-posta, kimlik numarası gibi bilgiler taşıyan ilanlar yayımlanmadan önce yöneticiye gider. Birkaç farklı kişi ilanda kişisel bilgi veya uygunsuz içerik bildirirse ilan karar verilene kadar gizlenir.' },
  { q: 'Yalan bir ilan gördüm. Ne yapmalıyım?', a: 'İlan sayfasındaki “Bu ilanı bildir” düğmesine basıp sebebi seçin. Üç farklı kişi bildirince ilan yetkilinin önüne düşer. Tek bir kişinin bildirimi ilanı kaldırmaz.' },
  { q: 'Neden günde yalnızca birkaç ilan verebiliyorum?', a: 'Yalan ilanları zorlaştırmak için bir kişi 24 saatte en fazla 3 ilan verebilir ve önce e-postasını doğrulaması gerekir.' },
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
