# FYNORA Frontend

React 18 + TypeScript + Vite + Tailwind CSS tabanlı FYNORA web istemcisi. Backend API'si ile `Axios` üzerinden
konuşur; JWT access token `sessionStorage` içinde tutulur (sekme kapanınca sonlanır, kalıcı depolamaya yazılmaz).

## Çalıştırma
```bash
cp .env.example .env
npm install
npm run dev
```
`.env` içindeki `VITE_API_BASE_URL` backend API kökünü gösterir (varsayılan `http://localhost:8080/api`).

> Not: Backend’de CORS yapılandırması bulunmadığından tarayıcıdan farklı origin’e istek için backend tarafında
> CORS ayarı veya geliştirme için bir ters proxy gerekir.

## Komutlar
- `npm run dev` — geliştirme sunucusu
- `npm run build` — TypeScript kontrolü + üretim derlemesi
- `npm test` — Vitest testleri

## Backend kapsamı
Yalnızca gerçek controller/DTO yapılarıyla desteklenen uç noktalar kullanılır. Kurum listeleme, kullanıcı/rol
yönetimi gibi backend uç noktası olmayan özellikler gösterilmez.
