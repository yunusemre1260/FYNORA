/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Backend API kök adresi (ör. https://<railway-domain>/api). Tanımsızsa http://localhost:8080/api kullanılır. */
  readonly VITE_API_BASE_URL?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
