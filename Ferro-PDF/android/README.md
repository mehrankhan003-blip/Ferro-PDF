<div align="center">

<img src="docs/banner.png" width="720" alt="FerroPDF — 0% Ads, Files stay on your own device" />

# FerroPDF — Free PDF Tools, Powered by Rust

**15 professional PDF tools in a whitish premium Android app, powered by a pure-Rust engine that runs 100% on your phone.**

### 0% Ads • Files stay on your own device • No uploads • No signup • Unlimited

**Online delivery. Local processing. Zero file upload — proven by the manifest.**

[![Build APK](https://img.shields.io/badge/GitHub%20Actions-Build%20APK-2088FF?logo=githubactions&logoColor=white)](#-get-the-apk-no-pc-needed)
[![Rust](https://img.shields.io/badge/Rust-pdfcore%20engine-DEA584?logo=rust&logoColor=white)](#-architecture)
[![Kotlin](https://img.shields.io/badge/Kotlin-native%20UI-7F52FF?logo=kotlin&logoColor=white)](#-architecture)
[![0% Ads](https://img.shields.io/badge/0%25%20Ads-no%20ads%20ever-FF3B30)](#-privacy-zero-upload-proof)
[![Privacy](https://img.shields.io/badge/Files%20stay%20on%20your%20own%20device-zero%20upload-22C55E)](#-privacy-zero-upload-proof)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Web version live](https://img.shields.io/badge/Web%20version-Live-E11D48?logo=googlechrome&logoColor=white)](https://mehrankhan003-blip.github.io/Ferro-PDF/)

<img src="docs/ui-preview.png" width="280" alt="Home screen: greeting, gradient privacy hero, floating search pill, quick-tools rail, popular tools and floating pill bottom navigation" />
<img src="docs/ui-preview-tool.png" width="280" alt="Tool screen: gradient-circle icon header, dashed drop zone, file chip, options card and big gradient action button" />
<img src="docs/ui-preview-success.png" width="280" alt="Success screen: animated check, saved file info, Share / Open / Save buttons and zero-upload privacy line" />

*Design previews of the whitish premium native Kotlin UI (home + tool + success).*

</div>

---

## ✨ Why this app is different

Most "free online PDF tools" upload your documents to a server. This app
**cannot** — it does not declare the Android `INTERNET` permission at all,
so the operating system physically blocks every network connection. Your
**Files stay on your own device** — PDFs, passwords, extracted text and converted files never leave it. **0% Ads**, no signup, unlimited.

The heavy lifting is done by **`pdfcore`**, a pure-Rust engine (bytes in,
bytes out — no filesystem, no network, no telemetry) compiled to a native
library for `arm64-v8a`, `armeabi-v7a` and `x86_64`, and called from a
native Kotlin UI through a small hand-written JNI bridge.

---

## Contents

- [Why this app is different](#-why-this-app-is-different)
- [Tools](#-tools)
- [Privacy: zero-upload proof](#-privacy-zero-upload-proof)
- [Get the APK (no PC needed)](#-get-the-apk-no-pc-needed)
- [Architecture](#-architecture)
- [Build it yourself](#-build-it-yourself)
- [Roadmap (honest status)](#-roadmap-honest-status)
- [FAQ](#-faq)
- [Contributing](#-contributing)
- [License & credits](#-license--credits)

> **Prefer the browser?** The same Rust engine runs on the web —
> **[FerroPDF Web is live](https://mehrankhan003-blip.github.io/Ferro-PDF/)**,
> 17 tools, **0% Ads**, **Files stay on your own device**, no install.


| | Typical "free PDF" apps & sites | **FerroPDF** |
|---|---|---|
| Your file goes to | Their server | **Nowhere — no INTERNET permission** |
| Ads | Banners, interstitials, fake buttons | **0% Ads** |
| Account | Signup walls, premium upsells | **No signup, ever** |
| Limits | Files/day, MB caps, watermarks | **Unlimited, no watermark** |
| Permissions | Storage, network, trackers | **Zero permissions** |
| Engine | Closed, server-side | **Open Rust core, on-device** |

## 🧰 Tools

| Tool | Category | What it does |
|---|---|---|
| **Merge PDF** | Organize | Combine multiple PDFs into one, in pick order |
| **Split / Extract** | Organize | Extract page ranges (`1, 3-5`) or split into one PDF per page |
| **Delete Pages** | Organize | Remove unwanted pages |
| **Reorder Pages** | Organize | Set a completely new page order |
| **Rotate PDF** | Edit | Rotate selected pages (or all) by 90° / 180° / 270° |
| **Watermark** | Edit | Text watermark with size, opacity, rotation and tile mode |
| **Page Numbers** | Edit | Stamp `Page {n} of {total}` with custom format and start |
| **Edit Metadata** | Edit | Title, author, subject, keywords — prefilled from the file |
| **PDF → Word** | Convert | Position-aware layout reconstruction: bordered tables, merged/shaded cells, two-column text, run styles |
| **Word → PDF** | Convert | DOCX paragraphs, headings, runs and tables to a clean PDF |
| **Protect PDF** | Secure | PDF 2.0 **AES-256 (V5/R6)** password protection |
| **Unlock PDF** | Secure | Remove password protection (password must be known) |
| **Extract Text** | Inspect | Pull the embedded text layer, preview + save as `.txt` |
| **PDF Info** | Inspect | Version, page count, page size, encryption, full metadata |
| **Repair PDF** | Inspect | Prune dead objects, renumber, recompress, clean re-save |

The whitish premium UI has a floating pill bottom navigation
(**Home / Tools / Recent / About**), a gradient privacy hero, a quick-tools
rail, search + category chips, and a Recent tab whose history list lives
only on the phone. Every tool screen shows the picked file with its page
count, takes its options, runs in the Rust engine behind an animated
progress-ring overlay, then **auto-saves the result to Downloads** and
offers **Share**, **Open** and **Save** on a success card.

## 🔒 Privacy: zero-upload proof

1. **No `INTERNET` permission** — check `app/src/main/AndroidManifest.xml`.
   The app declares *no permissions at all*. Android will not let it open
   a socket, period.
2. **No networking code or libraries** — the only dependencies are
   AndroidX Core / AppCompat / Material for the UI. No analytics, no ads,
   no crash reporters.
3. **The Rust core is bytes-in / bytes-out** — `pdfcore` has no HTTP
   client, no filesystem access and no telemetry. It cannot phone home.
4. **Files move only through system UI** — the Storage Access Framework
   picker reads what you choose; MediaStore writes results to Downloads;
   the share sheet sends only where *you* tap.
5. **Passwords stay in memory** — never logged, never persisted.

The app itself may be downloaded online (GitHub Releases / Actions artifact).
Your documents are processed locally, always. Offline use is a bonus;
**zero upload is the guarantee.**

## 📱 Get the APK

This app lives in the [`android/`](.) folder of the
[Ferro-PDF monorepo](https://github.com/mehrankhan003-blip/Ferro-PDF) —
web at the repo root, Android source here, APKs in Releases.

**Download:** grab the APK from
[**Releases**](https://github.com/mehrankhan003-blip/Ferro-PDF/releases/latest)
(allow "install unknown apps" for your browser/Files app once).
Current builds are debug-signed testing builds from GitHub Actions.

**Build via CI:** push to `main` touching `android/**`, or run
**Actions → Build FerroPDF APK → Run workflow**, then download the
`ferropdf-apk` artifact from the run.

**Cutting a release** (from the repo root):

```bash
git tag v1.0.0
git push origin v1.0.0
```

The release workflow builds the APK and attaches
`FerroPDF-v1.0.0.apk` to a GitHub Release automatically.

## 🏗 Architecture

```text
┌──────────────────────────────────────────────────────────────┐
│  Kotlin UI  (app/)                                           │
│  Splash → Home (headline, trust strip, search, grid)     │
│  Tool screens: SAF picker · options · progress · result      │
│  Save to Downloads (MediaStore) · Share sheet (FileProvider) │
└───────────────────────────┬──────────────────────────────────┘
                            │  byte arrays only
┌───────────────────────────▼──────────────────────────────────┐
│  pdfjni  (rust/pdfjni) — hand-written JNI bridge             │
│  catch_unwind on every call → errors become Kotlin           │
│  RuntimeExceptions, a bad file can never crash the app       │
└───────────────────────────┬──────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────┐
│  pdfcore  (rust/pdfcore) — pure Rust engine                  │
│  lopdf structure ops · AES-256 protect/unlock · metadata     │
│  watermark/page numbers · text extraction · repair          │
│  position-aware PDF→Word layout · Word→PDF                   │
│  No filesystem. No network. 12/12 integration tests.         │
└──────────────────────────────────────────────────────────────┘
        compiled by cargo-ndk → libpdfjni.so per ABI
        arm64-v8a · armeabi-v7a · x86_64
```

### Why hand-written JNI instead of UniFFI?

Every operation here is bytes-in / bytes-out, so the binding surface is
tiny and stable (15 functions). Hand-written JNI needs **no code
generation step, no JNA runtime and no extra Gradle plugin** in CI:
`cargo-ndk` emits one `.so` per ABI and Gradle packages it from
`jniLibs`. Fewer moving parts = the GitHub Actions build succeeds on the
first try, and the APK stays lean. UniFFI remains a good option if the
API surface ever grows complex object types.

### Pinned toolchain (reproducible CI)

| Piece | Version |
|---|---|
| JDK | Temurin 17 |
| Android platform / build-tools | 34 / 34.0.0 |
| Android NDK | 26.3.11579264 |
| Rust | 1.90.0 (locked deps require ≥ 1.89) + Android targets |
| cargo-ndk | 3.5.4 |
| Gradle (wrapper committed) | 8.7 |
| Android Gradle Plugin | 8.5.2 |
| Kotlin | 2.0.20 |
| AndroidX Core / AppCompat / Material | 1.13.1 / 1.7.0 / 1.12.0 |
| jni crate | 0.21.1 |
| lopdf / docx-rs / zip / quick-xml | 0.48.0 / 0.4.22 / 9.10.1 / 0.43.0 |

## 🛠 Build it yourself

Prerequisites: JDK 17, Android SDK 34 + NDK 26.3.11579264, Rust with the
Android targets, and `cargo-ndk` 3.5.4.

```bash
# 1. Rust engine tests (host)
cd rust && cargo test -p pdfcore --locked && cd ..

# 2. Native libraries into jniLibs
cd rust
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \
  -o ../app/src/main/jniLibs build --release --locked -p pdfjni
cd ..

# 3. APK
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Regenerate icons / UI previews (Pillow):

```bash
python3 tools/generate_assets.py
```

## 🗺 Roadmap (honest status)

- **PDF → JPG/PNG + page thumbnails** — needs a renderer (PDFium per ABI);
  `lopdf` manipulates structure, it does not render. Designed, not faked.
- **JPG/PNG → PDF, compress, crop, sign** — designed on the same core.
- **PDF → Excel / PowerPoint, OCR** — roadmap; scanned PDFs have no text
  layer to extract, and this app will never pretend otherwise.
- **PDF → Word fidelity** — bordered tables/columns/shading are
  reconstructed and tested; borderless tables, forms/posters and
  Urdu/Arabic RTL shaping are next fidelity layers. No converter can
  honestly promise 100% for every PDF.


## ❓ FAQ

**Is it really free? What's the catch?**
Yes — **0% Ads**, no signup, no watermark, unlimited. There is no
server to pay for, because your phone does the work.

**Are my files uploaded anywhere?**
No — the app cannot. It declares no `INTERNET` permission, so Android
itself blocks every connection. **Files stay on your own device.**
See [Privacy: zero-upload proof](#-privacy-zero-upload-proof).

**Why is there no PDF → JPG yet?**
Rendering pages needs a renderer (PDFium per ABI); `lopdf` manipulates
PDF structure but does not render. It is designed and on the roadmap —
never faked. The [web version](https://mehrankhan003-blip.github.io/Ferro-PDF/)
already has PDF → JPG/PNG via a badged JS engine.

**Can it open password-protected PDFs?**
Yes — Unlock removes protection when you know the password, and
Protect adds PDF 2.0 **AES-256 (V5/R6)** protection. Passwords stay
in memory on your phone.

**Does it work offline?**
Completely. Offline is not a mode here — it is the only way the app
can work.

## 🤝 Contributing

Issues and pull requests are welcome. Ground rules that keep FerroPDF
what it is:

1. **Zero upload is non-negotiable.** No `INTERNET` permission, no
   analytics, no telemetry, no "optional" cloud mode — ever.
2. **No ads, no signup walls, no artificial limits.**
3. **Honest status.** Roadmap features are never presented as working.
4. **Test the engine.** Changes to `pdfcore` need tests
   (`cargo test -p pdfcore` must stay green).

## 📄 License & credits

MIT — see [LICENSE](LICENSE) and [NOTICE](NOTICE).

Built with [lopdf](https://github.com/J-F-Liu/lopdf) (MIT),
[docx-rs](https://github.com/bokuweb/docx-rs) (MIT),
[zip](https://github.com/zip-rs/zip2) (MIT),
[quick-xml](https://github.com/tafia/quick-xml) (MIT) and
[jni](https://github.com/jni-rs/jni-rs) (MIT/Apache-2.0).
The `pdfcore` engine is vendored from the FerroPDF Rust project.

---

<div align="center"><sub>Developed by <a href="https://github.com/mehrankhan003-blip"><img src="https://img.shields.io/badge/GitHub-Jerryx-181717?style=flat-square&logo=github&logoColor=white" alt="Jerryx on GitHub" /></a> · FerroPDF — 0% Ads • Files stay on your own device</sub></div>
