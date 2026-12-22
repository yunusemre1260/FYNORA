// FYNORA demo veri oluşturucu. Backend http://localhost:8080 adresinde çalışıyor olmalıdır.
// Kullanım: node scripts/seed-demo.mjs
// Not: demo.admin@fynora.local hesabı oluşturulduktan sonra SUPER_ADMIN yapmak için docs/DEMO_GUIDE.md'deki psql komutunu çalıştırın.
const base = process.env.FYNORA_API_URL || 'http://localhost:8080/api';
// Guvenlik: demo sifresi herkesce bilinir; bu betik yalnizca yerel bilgisayarda calisir.
if (!['localhost', '127.0.0.1', '[::1]'].includes(new URL(base).hostname)) {
  console.error('Demo verileri yalnizca yerel ortama eklenebilir: ' + base);
  process.exit(1);
}
const password = 'Demo1234!';

async function call(method, path, body, token) {
  const res = await fetch(base + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  const json = await res.json().catch(() => ({}));
  return { status: res.status, json };
}

async function auth(email, fullName) {
  let r = await call('POST', '/auth/login', { email, password });
  if (r.status !== 200) r = await call('POST', '/auth/register', { fullName, email, password });
  if (r.status >= 400) throw new Error(JSON.stringify(r));
  return r.json.data;
}

const user = await auth('demo.user@fynora.local', 'Demo Kullanici');
const finder = await auth('demo.finder@fynora.local', 'Demo Bulan');
const admin = await auth('demo.admin@fynora.local', 'Demo Yonetici');
console.log(`Demo hesapları hazır (${user.email}, ${finder.email}, ${admin.email}). Yönetici rolü: ${admin.role}`);

const cats = (await call('GET', '/categories')).json.data;
const find = (name) => cats.find((c) => c.name === name);
const electronic = find('Elektronik');
const bags = find('Çanta ve Cüzdan');
const docs = find('Belgeler ve Kartlar');
const keys = find('Anahtar');
const studentCard = docs?.children.find((x) => x.name === 'Öğrenci kartı');
const headphones = electronic?.children.find((x) => x.name === 'Kulaklık');

const existing = (await call('GET', '/reports?page=0&size=100')).json.data.content;
const existingTitles = new Set(existing.map((r) => r.title));
const now = Date.now();
const iso = (hoursAgo) => new Date(now - hoursAgo * 3600000).toISOString();

const reports = [
  { token: user.accessToken, body: { title: 'Siyah deri cüzdan', description: 'Merkez kütüphane ikinci kattaki masada unutuldu; içinde öğrenci kartı ve iki anahtar vardı.', categoryId: bags.id, type: 'LOST', incidentAt: iso(5), location: 'Merkez Kütüphane 2. Kat', brand: 'Derimod', color: 'Siyah', distinguishingFeatures: 'İç dikişi kırmızı, kart bölmesinde hafif çizik.' } },
  { token: user.accessToken, body: { title: 'Kaybolan öğrenci kartı', description: 'Mühendislik fakültesi kantininde düşürmüş olabilirim. Öğrenci numaramla doğrulanabilir.', categoryId: docs.id, subCategoryId: studentCard?.id, type: 'LOST', incidentAt: iso(9), location: 'Mühendislik Fakültesi Kantini', color: 'Beyaz' } },
  { token: user.accessToken, body: { title: 'Mavi sırt çantası', description: 'Otobüs durağında bıraktım; içinde defter ve su matarası bulunuyordu.', categoryId: bags.id, type: 'LOST', incidentAt: iso(26), location: 'Kampüs Otobüs Durağı', color: 'Mavi', brand: 'U.S. Polo', distinguishingFeatures: 'Ön cebinde küçük sarı kedi anahtarlık.' } },
  { token: finder.accessToken, body: { title: 'Bulunan kablosuz kulaklık', description: 'Kütüphane girişindeki koltukta bulundu. Şarj kutusu üzerinde küçük bir çizik var.', categoryId: electronic.id, subCategoryId: headphones?.id, type: 'FOUND', incidentAt: iso(2), location: 'Merkez Kütüphane Giriş', brand: 'Apple', color: 'Beyaz', model: 'AirPods 3', distinguishingFeatures: 'Şarj kutusunun sol alt köşesinde çizik.' } },
  { token: finder.accessToken, body: { title: 'Bulunan anahtarlık', description: 'Spor salonu soyunma odasında tezgah üzerinde bulundu; üzerinde üç anahtar ve turuncu etiket var.', categoryId: keys.id, type: 'FOUND', incidentAt: iso(7), location: 'Spor Salonu Soyunma Odası', color: 'Turuncu', distinguishingFeatures: 'Turuncu plastik etiket ve mavi anahtar göbeği.' } },
];

let headphoneId = null;
for (const r of reports) {
  if (existingTitles.has(r.body.title)) {
    const found = (await call('GET', '/reports?page=0&size=100')).json.data.content.find((x) => x.title === r.body.title);
    if (r.body.title === 'Bulunan kablosuz kulaklık') headphoneId = found?.id;
    console.log('atlandı (zaten var):', r.body.title);
    continue;
  }
  const res = await call('POST', '/reports', r.body, r.token);
  console.log('oluşturuldu:', res.status, res.json.data?.id, r.body.title, res.json.data?.status);
  if (r.body.title === 'Bulunan kablosuz kulaklık') headphoneId = res.json.data?.id;
}

if (headphoneId) {
  const myClaims = (await call('GET', '/claims/my?page=0&size=100', null, user.accessToken)).json.data?.content ?? [];
  if (!myClaims.some((c) => c.reportId === headphoneId)) {
    const claim = await call('POST', '/claims', {
      itemReportId: headphoneId,
      justification: 'Kulaklık benim; kutusunun sol alt köşesinde çizik var.',
      verificationDetails: 'Kutunun içinde sağ kulaklığın silikon başlığı küçük beden takılıydı.',
      evidences: [{ description: 'Faturada kulaklık seri numarası kayıtlı.' }],
    }, user.accessToken);
    console.log('demo sahiplik talebi:', claim.status, claim.json.data?.id, claim.json.data?.status);
  } else {
    console.log('demo sahiplik talebi zaten var.');
  }
}

if (admin.role !== 'SUPER_ADMIN') {
  console.log('\nÖNEMLİ: demo.admin@fynora.local hesabını SUPER_ADMIN yapın:');
  console.log(`psql -U postgres -d fynora_db -c "update users set global_role='SUPER_ADMIN' where email='demo.admin@fynora.local';"`);
}
