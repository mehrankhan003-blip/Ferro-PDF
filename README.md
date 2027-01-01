<div align="center">

<img src="banner.png" width="720" alt="FerroPDF — 0% Ads, Files stay on your own device" />

# FerroPDF — Free PDF Tools (Web)

### 0% Ads • Files stay on your own device • No uploads • No signup • Unlimited

[![0% Ads](https://img.shields.io/badge/0%25%20Ads-no%20ads%20ever-FF3B30)](#)
[![Privacy](https://img.shields.io/badge/Files%20stay%20on%20your%20own%20device-zero%20upload-22C55E)](#)
[![Rust](https://img.shields.io/badge/Rust-WebAssembly%20engine-DEA584?logo=rust&logoColor=white)](#)

<img src="preview-home.png" width="720" alt="FerroPDF light professional web UI preview (design render)" />

</div>

Static site, light professional UI. **0% Ads. Files stay on your own device.** Online delivery, local processing, zero file upload.
The Rust `pdfcore` engine runs in the browser tab via WebAssembly; user files
are never sent anywhere. The only network requests are the page, the `.wasm`
engine, fonts, and — only when a JS-engine tool is opened — PDF.js / pdf-lib
from CDN (files still never upload).

## Files

| File | What |
|---|---|
| `index.html` | The whole light professional UI (home, search, categories, 17 tool workspaces) |
| `logo.png` / `favicon.png` / `banner.png` | FerroPDF logo, favicon and README banner |
| `pkg/pdfwasm.js` | wasm-bindgen JS glue (no-modules target) |
| `pkg/pdfwasm_bg.wasm` | Rust engine (2.51 MB raw, ~945 KB gzip) |
| `web-single.html` | Single-file build, WASM base64-inlined (3.17 MB) — for artifact embedding |
| `test-node.cjs` | Node test harness over the shipped glue+wasm (`node test-node.cjs`) |
| `build-single.py` | Regenerates `web-single.html` |
| `preview-home.png` | Light professional UI preview (design render) |

Tools: 14 on the Rust engine (Merge, Split, Organize, Rotate, Info,
PDF→Word, Word→PDF, PDF→Text, Watermark, Page Numbers, Metadata, Repair,
Protect AES-256, Unlock) and 3 on a lazy-loaded JS engine (PDF→JPG/PNG via
PDF.js, JPG→PDF and Compress via pdf-lib), badged as such in the UI.

## Host on GitHub Pages

1. Push these files to a repo named **`ferropdf-web`** (files at repo root).
2. Repo → Settings → Pages → Source: **Deploy from a branch**, branch `main`,
   folder `/ (root)`.
3. Site goes live at `https://mehrankhan003-blip.github.io/ferropdf-web/`.
   GitHub Pages serves `.wasm` with the correct MIME type and gzip, so the
   engine download is ~945 KB. No server config, no build step at deploy time.

Any static host works the same (Netlify, Cloudflare Pages, Vercel static).
For `file://` or artifact embedding, use `web-single.html` instead — it needs
no sibling files (JS-engine tools still need internet for their CDN libs).

## Rebuild the engine

```bash
export RUSTUP_HOME=~/workspace/tools/rust/rustup
export CARGO_HOME=~/workspace/tools/rust/cargo
export PATH=~/workspace/tools/rust/cargo/bin:$PATH
cd ~/workspace/pdf-toolkit-rust
cargo test -p pdfcore
cargo build --release -p pdfwasm --target wasm32-unknown-unknown
# wasm-bindgen CLI must match the crate version (0.2.132):
wasm-bindgen --target no-modules --out-dir web/pkg --out-name pdfwasm \
  target/wasm32-unknown-unknown/release/pdfwasm.wasm
node web/test-node.cjs
# optional smallest single file (raw size matters, not gzip):
wasm-opt -Oz --all-features web/pkg/pdfwasm_bg.wasm -o /tmp/pdfwasm_opt.wasm
python3 web/build-single.py /tmp/pdfwasm_opt.wasm
```

Note: `wasm-opt -Oz` shrinks raw wasm (2.51→2.31 MB) but its gzip is slightly
*larger* (989 KB vs 945 KB), so the hosted `pkg/` keeps the un-opted wasm and
only the single-file build uses the opted one.

## Honest limitations

- PDF→Word is position-aware reconstruction (tables/columns/colours/bold);
  scanned PDFs have no text layer and need OCR (roadmap, not faked).
- Compress is structure recompression via pdf-lib (object streams); image-heavy
  PDFs may not shrink — the UI says so and returns the original instead of a
  bigger file. Real image recompression waits for PDFium.
- Repair is a clean re-save (prune/renumber/recompress), not deep xref recovery.
- Large files are bounded by mobile browser memory; processing is synchronous
  in-tab (progress overlay shown; a Web Worker is the next step).
- Watermark/page-number stamps use Helvetica (WinAnsi) — Urdu/Arabic stamp
  text needs an embedded font (roadmap).

---

<div align="center"><sub>Developed by <a href="https://github.com/mehrankhan003-blip"><img src="https://img.shields.io/badge/GitHub-Jerryx-181717?logo=github&logoColor=white" alt="Jerryx on GitHub" /></a> · FerroPDF — 0% Ads • Files stay on your own device</sub></div>
