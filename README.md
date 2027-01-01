<div align="center">

<img src="banner.png" width="760" alt="FerroPDF — 0% Ads, Files stay on your own device" />

# FerroPDF

### Every PDF tool. Zero uploads.

**17 professional PDF tools on the web + a 15-tool Android app — all running entirely on your device — powered by a Rust engine compiled to WebAssembly. Your documents are never sent to a server, because there is no server.**

### 0% Ads • Files stay on your own device • No uploads • No signup • Unlimited

<br />

[![▶ Open FerroPDF — Live](https://img.shields.io/badge/%E2%96%B6%20Open%20FerroPDF-Live%20Demo-E11D48?style=for-the-badge)](https://mehrankhan003-blip.github.io/Ferro-PDF/)
[![⬇ Download Android APK](https://img.shields.io/badge/%E2%AC%87%20Download-Android%20APK-22C55E?style=for-the-badge&logo=android&logoColor=white)](https://github.com/mehrankhan003-blip/Ferro-PDF/releases/latest)

<br />

[![0% Ads](https://img.shields.io/badge/0%25%20Ads-no%20ads%20ever-FF3B30?style=flat-square)](#-why-ferropdf)
[![Privacy](https://img.shields.io/badge/Files%20stay%20on%20your%20own%20device-zero%20upload-22C55E?style=flat-square)](#-privacy-you-can-verify-it-yourself)
[![Rust](https://img.shields.io/badge/Rust-WebAssembly%20engine-DEA584?style=flat-square&logo=rust&logoColor=white)](#-architecture)
[![Tools](https://img.shields.io/badge/17%20tools-14%20Rust%20%2B%203%20JS-111318?style=flat-square)](#-tools)
[![No signup](https://img.shields.io/badge/No%20signup-no%20watermark%20%C2%B7%20unlimited-0EA5E9?style=flat-square)](#-why-ferropdf)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=flat-square)](#-license)

<img src="preview-home.png" width="900" alt="FerroPDF — light professional web UI with pink hero, trust strip and colorful tool tiles" />

<div align="center">
<img src="preview-mobile.png" width="300" alt="FerroPDF on mobile — real screenshot" />
<br/><sub>Real screenshot — FerroPDF on mobile</sub>
</div>

*Light, professional, mobile-first UI. Works on phone and desktop — no install, no account.*

</div>

---

## Contents

- [Why FerroPDF](#-why-ferropdf)
- [Tools](#-tools)
- [Android app](#-android-app)
- [Privacy: you can verify it yourself](#-privacy-you-can-verify-it-yourself)
- [Architecture](#-architecture)
- [Quick start](#-quick-start)
- [Self-hosting](#-self-hosting)
- [Project structure](#-project-structure)
- [Rebuilding the Rust engine](#-rebuilding-the-rust-engine)
- [Roadmap](#-roadmap)
- [Honest limitations](#-honest-limitations)
- [FAQ](#-faq)
- [Contributing](#-contributing)
- [License](#-license)

---

## ✨ Why FerroPDF

Most "free online PDF tools" work like this: you upload your document to
someone else's server, wait in a queue, get ads and a signup wall, and
trust that your file was really deleted afterwards.

FerroPDF removes the server from the equation. The page you open **is**
the whole product: a Rust PDF engine compiled to WebAssembly that runs
inside your browser tab. Pick a file, it is processed on your device,
and the result is saved back to your device. Nothing in between.

| | Typical upload-based PDF sites | **FerroPDF** |
|---|---|---|
| Your file goes to | Their server | **Nowhere — processed in your tab** |
| Ads | Banners, popups, fake download buttons | **0% Ads** |
| Account | Signup walls, "free plan" limits | **No signup, ever** |
| Limits | Files/day, MB caps, watermarks | **Unlimited files, no watermark** |
| Passwords | Typed into a stranger's website | **Never leave your device** |
| Works offline | No | **Yes, after first load** |
| Engine | Closed server code | **Open Rust core → WebAssembly** |

> **Online delivery. Local processing. Zero file upload.**
> The site is delivered over the internet like any web page — but your
> documents are processed locally, always. **Files stay on your own device.**

### Highlights

| | |
|---|---|
| 🦀 **Real Rust engine** | 14 tools run on `pdfcore`, a pure-Rust engine (bytes in, bytes out — no filesystem, no network, no telemetry) compiled to WebAssembly. |
| 🔐 **AES-256 protection** | PDF 2.0 (V5/R6) password protection and unlock, done locally. Your password is never transmitted. |
| 📄 **Position-aware PDF → Word** | Reconstructs bordered tables, merged/shaded cells, two-column layouts, colours and run styles from exact glyph positions — not a plain text dump. |
| 📱 **Built for phones** | Mobile-first UI, tap-to-browse + drag-and-drop, and a native Save/Share flow so results land in your Gallery/Files. |
| ⚡ **Instant & unlimited** | No queue, no upload wait, no daily cap. Engine download is ~945 KB gzipped, then cached. |
| 🧪 **Tested engine** | The shipped WebAssembly build passes a 13/13 automated test suite (merge, split, protect/unlock round-trip, PDF↔Word, watermark, metadata, repair). |

---

## 🧰 Tools

17 tools, grouped by job. Every tool shows which engine powers it —
**Rust** tools run on the WebAssembly core; **JS** tools are clearly
badged in the UI and will move to Rust when the PDFium renderer lands.

### Organize

| Tool | Engine | What it does |
|---|---|---|
| **Merge PDF** | 🦀 Rust | Combine multiple PDFs into one, in your chosen order |
| **Split / Extract** | 🦀 Rust | Extract page ranges (`1, 3-5`) or split into one PDF per page |
| **Organize Pages** | 🦀 Rust | Reorder and delete pages |
| **Rotate PDF** | 🦀 Rust | Rotate selected pages (or all) by 90° / 180° / 270° |

### Convert

| Tool | Engine | What it does |
|---|---|---|
| **PDF → Word** | 🦀 Rust | Position-aware layout reconstruction: bordered tables, merged/shaded cells, two-column text, heading styles, bold/italic/colour runs |
| **Word → PDF** | 🦀 Rust | DOCX paragraphs, headings, runs and tables to a clean PDF |
| **PDF → Text** | 🦀 Rust | Extract the embedded text layer, copy or save as `.txt` |
| **PDF → JPG / PNG** | JS | Render pages at 150–600 DPI with quality control, page ranges and ZIP download |
| **JPG / PNG → PDF** | JS | Images to PDF with page size (A4 / Letter / fit), margins and reordering |
| **Compress PDF** | JS | Structure recompression with before/after size report |

### Edit

| Tool | Engine | What it does |
|---|---|---|
| **Watermark** | 🦀 Rust | Text watermark with size, opacity, rotation, position and tile mode |
| **Page Numbers** | 🦀 Rust | Stamp `Page {n} of {total}` with custom format and start number |
| **Edit Metadata** | 🦀 Rust | Title, author, subject, keywords — prefilled from the file |

### Secure & inspect

| Tool | Engine | What it does |
|---|---|---|
| **Protect PDF** | 🦀 Rust | PDF 2.0 **AES-256 (V5/R6)** password protection |
| **Unlock PDF** | 🦀 Rust | Remove password protection (password must be known) |
| **PDF Info** | 🦀 Rust | Version, page count, page sizes, encryption state, full metadata |
| **Repair PDF** | 🦀 Rust | Prune dead objects, renumber, recompress, clean re-save |

---

## 📱 Android app

FerroPDF also ships as a native Android app — same Rust `pdfcore`
engine, compiled to a native library and called from a light whitish
Kotlin UI through a hand-written JNI bridge. Source lives in
[`android/`](android/) in this repository.

<div align="center">
<img src="android/docs/ui-preview.png" width="240" alt="FerroPDF Android home — greeting, gradient privacy hero, quick tools, floating pill navigation" />
<img src="android/docs/ui-preview-tool.png" width="240" alt="FerroPDF Android tool screen — dashed drop zone, options card, gradient action button" />
<img src="android/docs/ui-preview-success.png" width="240" alt="FerroPDF Android success screen — Share / Open / Save" />
</div>

| | Android app |
|---|---|
| **Tools** | **15** — Merge, Split, Delete pages, Reorder, Rotate, Watermark, Page Numbers, Metadata, Protect (AES-256), Unlock, Extract Text, PDF → Word, Word → PDF, PDF Info, Repair |
| **Permissions** | **Zero.** No `INTERNET` permission — Android itself blocks any network access. **Files stay on your own device**, provably. |
| **Ads / signup** | **0% Ads**, no signup, no watermark, unlimited |
| **UI** | Light whitish premium native UI — greeting home, floating search, quick-tools rail, Recent history (local only), floating pill bottom navigation |
| **Engine** | Rust `pdfcore` via JNI, 3 ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`), results auto-saved to Downloads + Share sheet |

**Download:** grab the APK from
[**Releases**](https://github.com/mehrankhan003-blip/Ferro-PDF/releases/latest)
(allow "install unknown apps" for your browser/Files app once).
Current builds are debug-signed testing builds produced by GitHub
Actions; a release-signed build is on the roadmap.

**Build it yourself:** push to `main` touching `android/**` (or run
**Actions → Build FerroPDF APK → Run workflow**) and download the
`ferropdf-apk` artifact. Locally: JDK 17 + Android SDK/NDK + Rust with
`cargo-ndk`, then `./gradlew assembleDebug` inside `android/` — full
details in [`android/README.md`](android/README.md).

**Cutting a release:** tag and push — the release workflow builds the
APK and attaches it to a GitHub Release automatically:

```bash
git tag v1.0.0
git push origin v1.0.0
```

> PDF → JPG/PNG is web-only for now (JS engine); it joins the app when
> the PDFium renderer lands in the Rust core. Nothing is faked.

---

## 🔒 Privacy: you can verify it yourself

Privacy claims are cheap. FerroPDF is built so you don't have to take
anyone's word for it:

1. **Open DevTools → Network tab**, then use any tool. You will see the
   page, the `.wasm` engine and fonts load — and **no request carrying
   your file**, ever. Processing produces zero network traffic.
2. **Turn on airplane mode** after the page loads. The Rust tools keep
   working, because everything they need is already on your device.
3. **There is no backend.** This repository is a static site
   (`index.html` + `pkg/`). No API, no database, no analytics, no ad
   network, no cookies for tracking.
4. **Passwords stay in memory.** Protect/Unlock passwords are used
   inside the tab and never logged, stored or transmitted.
5. **The only third-party requests** are fonts, and — only when you
   open a JS-engine tool — the PDF.js / pdf-lib libraries from CDN.
   Even then, your file is processed locally; the libraries come to
   your file, your file never goes to them.

**0% Ads. Files stay on your own device.** That is the product.

---

## 🏗 Architecture

One Rust core, two deliveries: WebAssembly for the browser, and a
native library behind a JNI bridge for the Android app in
[`android/`](android/). Write the logic once, ship it everywhere,
upload nothing.

```mermaid
flowchart LR
    A["Your PDF<br/>(stays on device)"] --> B["FerroPDF UI<br/>index.html · light professional"]
    B -->|"bytes only"| C["pdfwasm<br/>wasm-bindgen glue"]
    C --> D["pdfcore — pure Rust engine<br/>lopdf structure ops · AES-256<br/>position-aware PDF→Word layout<br/>Word→PDF · metadata · repair"]
    D -->|"result bytes"| B
    B --> E["Save / Share<br/>Downloads · Gallery · Files"]
    B -.->|"JS-badged tools only"| F["PDF.js / pdf-lib<br/>(lazy-loaded, still local)"]
```

```text
┌──────────────────────────────────────────────────────────────┐
│  Browser tab — everything below happens on your device      │
│                                                              │
│  index.html        UI: home, search, categories,            │
│                    17 tool workspaces, Save/Share flow       │
│        │  byte arrays only                                   │
│  pkg/pdfwasm.js    wasm-bindgen glue (no-modules target)     │
│        │                                                     │
│  pkg/pdfwasm_bg.wasm   pdfcore — pure Rust engine            │
│                    No filesystem. No network. No telemetry.  │
│                    13/13 shipped-build tests passing.        │
└──────────────────────────────────────────────────────────────┘
        Hosted as static files. No server-side code exists.
```

**Design rules the engine follows:**

- **Bytes in, bytes out** — `pdfcore` never touches the filesystem or
  the network, so it is safe to run anywhere: browser, Android, tests.
- **Honest badging** — if a tool is not on the Rust engine yet, the UI
  says so. Nothing is faked.
- **Fail clearly** — corrupted or password-protected files produce a
  plain-language message (and a password prompt where supported),
  never a silent wrong result.

---

## 🚀 Quick start

**Just use it:** open **[mehrankhan003-blip.github.io/Ferro-PDF](https://mehrankhan003-blip.github.io/Ferro-PDF/)**,
pick a tool, drop your file, save the result. That's it — no install,
no account.

**Run it locally:** any static file server works.

```bash
git clone https://github.com/mehrankhan003-blip/Ferro-PDF.git
cd Ferro-PDF
python3 -m http.server 8000
# open http://localhost:8000
```

> Serve it over `http://` rather than opening `index.html` as a
> `file://` URL — browsers restrict WebAssembly loading from `file://`.

---

## 🌐 Self-hosting

FerroPDF is static files only, so hosting is a copy operation:

1. Fork or clone this repository.
2. Push it to GitHub and enable **Settings → Pages → Deploy from a
   branch → `main` / `(root)`** — or drop the folder on Netlify,
   Cloudflare Pages or Vercel static hosting.
3. Done. No build step, no environment variables, no server config.
   GitHub Pages serves `.wasm` with the correct MIME type and gzip,
   so the engine download is ~945 KB.

Your self-hosted copy has exactly the same privacy property: visitors'
files are processed in their own tabs, never on your host.

---

## 📁 Project structure

```text
Ferro-PDF/
├── index.html            # Web app: UI + 17 tool workspaces (GitHub Pages root)
├── pkg/
│   ├── pdfwasm.js        # wasm-bindgen JS glue (no-modules)
│   ├── pdfwasm_bg.wasm   # Rust pdfcore engine (2.51 MB, ~945 KB gzip)
│   ├── pdfwasm.d.ts      # TypeScript definitions for the glue
│   └── pdfwasm_bg.wasm.d.ts
├── logo.png / favicon.png / banner.png
├── preview-home.png      # Web UI preview shown above
├── android/              # Android app source (Kotlin UI + Rust JNI engine)
│   ├── app/              # Kotlin app, zero permissions
│   ├── rust/             # pdfcore + pdfjni crates
│   ├── docs/             # App icon + UI previews
│   └── README.md         # Android build details
├── .github/workflows/
│   ├── build-apk.yml     # Push to android/** → APK artifact
│   └── release-apk.yml   # Tag v* → GitHub Release with APK attached
├── LICENSE / NOTICE
└── README.md             # You are here
```

---

## 🦀 Rebuilding the Rust engine

The engine source (`pdfcore` + `pdfwasm` crates) lives with the
FerroPDF Rust project; this repository ships the compiled WebAssembly.
To rebuild `pkg/` from source:

```bash
# Rust toolchain with the wasm target
rustup target add wasm32-unknown-unknown

cargo test -p pdfcore
cargo build --release -p pdfwasm --target wasm32-unknown-unknown

# wasm-bindgen CLI must match the crate version (0.2.132)
wasm-bindgen --target no-modules --out-dir web/pkg --out-name pdfwasm \
  target/wasm32-unknown-unknown/release/pdfwasm.wasm
```

Then verify the shipped build against the automated suite
(merge / split / AES-256 protect+unlock / PDF↔Word / watermark /
metadata / repair — **13/13 passing** on the current build).

---

## 🗺 Roadmap

- [x] Rust core → WebAssembly, 14 tools on the Rust engine
- [x] Position-aware PDF → Word (tables, merged/shaded cells, columns)
- [x] AES-256 (PDF 2.0 V5/R6) protect & unlock, fully local
- [x] Light professional mobile-first UI, Save/Share flow
- [ ] **PDFium renderer** — move PDF → JPG/PNG, JPG → PDF and Compress
      onto the Rust engine; page thumbnails everywhere
- [ ] **Web Worker processing** — keep the UI responsive on very
      large files
- [ ] **Borderless-table detection** + anchored-frame fallback for
      forms/posters in PDF → Word
- [ ] **OCR** for scanned PDFs (on-device model, still zero upload)
- [ ] PDF → Excel / PowerPoint, redact, compare, PDF/A
- [ ] Embedded fonts for Urdu/Arabic watermark & stamp text

Roadmap items are **designed, not faked** — a tool appears in the UI
only when it really works on your device.

---

## ⚠️ Honest limitations

- **PDF → Word** is position-aware reconstruction (tables, columns,
  colours, bold). Bordered/structured documents come out near-identical;
  no converter can honestly promise 100% for every PDF, because a PDF
  stores positioned glyphs, not Word paragraphs.
- **Scanned PDFs** have no text layer, so text extraction and
  PDF → Word need OCR — on the roadmap, never faked.
- **Compress** is structure recompression (object streams). Image-heavy
  PDFs may not shrink; the UI says so and returns the original rather
  than a bigger file. Real image recompression waits for PDFium.
- **Repair** is a clean re-save (prune / renumber / recompress), not
  deep cross-reference recovery.
- **Very large files** are bounded by your device's browser memory;
  processing is synchronous in-tab with a progress overlay (a Web
  Worker is the next step).
- **Watermark / page-number stamps** use Helvetica (WinAnsi) —
  Urdu/Arabic stamp text needs an embedded font (roadmap).

---

## ❓ FAQ

**Is it really free? What's the catch?**
Yes — **0% Ads**, no signup, no watermark, unlimited. There is no
server to pay for, because your device does the work. That is the
whole business model: there isn't one.

**Are my files uploaded anywhere?**
No. **Files stay on your own device.** Verify it yourself in the
Network tab, or switch on airplane mode after load — see
[Privacy](#-privacy-you-can-verify-it-yourself).

**Does it work on my phone?**
Yes. The UI is mobile-first, and results save through the native
Save/Share sheet to your Gallery or Files. Add it to your home screen
and it opens like an app.

**Why do 3 tools say "JS engine"?**
PDF → JPG/PNG, JPG → PDF and Compress need a page renderer. Until the
PDFium renderer is integrated into the Rust core, they run on
lazy-loaded PDF.js / pdf-lib — still 100% local, and badged honestly
in the UI.

**Can it open password-protected PDFs?**
Yes — tools that read pages prompt for the password in-page, and the
Unlock tool removes protection when you know the password. Passwords
never leave your device.

**Is there an Android app?**
Yes — see [Android app](#-android-app). It runs the same Rust core
natively (Kotlin UI + JNI) with **zero permissions**: it doesn't even
declare the `INTERNET` permission, so Android itself blocks any
network access. Download the APK from
[Releases](https://github.com/mehrankhan003-blip/Ferro-PDF/releases/latest);
source is in [`android/`](android/).

---

## 🤝 Contributing

Issues and pull requests are welcome. Ground rules that keep FerroPDF
what it is:

1. **Zero upload is non-negotiable.** No feature may send a user file,
   password or extracted text anywhere — no analytics, no telemetry,
   no "optional" cloud mode.
2. **No ads, no signup walls, no artificial limits.**
3. **Honest badging.** If a tool isn't on the Rust engine, the UI must
   say so; roadmap features are never presented as working.
4. **Test the engine.** Changes to `pdfcore` need tests; the shipped
   WASM suite must stay green.

---

## 📄 License

MIT — free to use, copy, modify and self-host.

Built with [lopdf](https://github.com/J-F-Liu/lopdf) (MIT),
[docx-rs](https://github.com/bokuweb/docx-rs) (MIT),
[zip](https://github.com/zip-rs/zip2) (MIT),
[quick-xml](https://github.com/tafia/quick-xml) (MIT),
[wasm-bindgen](https://github.com/rustwasm/wasm-bindgen) (MIT/Apache-2.0),
and — for the JS-badged tools — [PDF.js](https://mozilla.github.io/pdf.js/)
(Apache-2.0) and [pdf-lib](https://pdf-lib.js.org/) (MIT).

---

<div align="center">

**FerroPDF — Every PDF tool. Zero uploads.**

**0% Ads • Files stay on your own device • No uploads • No signup • Unlimited**

<sub>Developed by <a href="https://github.com/mehrankhan003-blip"><img src="https://img.shields.io/badge/GitHub-Jerryx-181717?style=flat-square&logo=github&logoColor=white" alt="Jerryx on GitHub" /></a></sub>

</div>
