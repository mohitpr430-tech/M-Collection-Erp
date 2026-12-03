# Vendored scanner library

`html5-qrcode@2.3.8` (UMD bundle) is vendored here as `html5-qrcode.min.js`
so the scanner page never loads anything from a CDN at runtime.

If the file is missing (e.g. after a fresh clone that excluded binaries),
restore it once from your local copy or from npm — this is a build-time
step, never a runtime dependency:

```bash
curl -fsSL -o m_collection_erp/public/js/html5-qrcode.min.js \
  https://cdn.jsdelivr.net/npm/html5-qrcode@2.3.8/html5-qrcode.min.js
```

Without the file, the `/app/mc-scanner` page still works using the manual
SKU search fallback (no camera capture).
