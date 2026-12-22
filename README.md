# VoiceFlow

A free, privacy-first Android alternative to Wispr Flow for floating voice dictation and 5-tone phrase rewriting. Run it **100% offline at ₹0 cost using local on-device models**, or bring your own paid frontier model API keys with **zero developer servers, zero middlemen, zero analytics, and zero data collection**.

---

## Privacy & Offline Architecture

- **Free Offline Mode (`Local (On-Device)`)**: A completely free local alternative to subscription voice dictation apps. Download mobile-compatible speech-to-text (`sherpa-onnx`) and rewrite LLM (`MediaPipe tasks-genai`) models once inside **Models → Local (On-Device)**. After download, dictation and 5-tone rewriting run **100% offline on your phone** with **zero internet access** and **₹0 cost**.
- **Use Paid Frontier Model APIs Safely (Direct BYOK, Zero Middleman)**: Already have paid API access to frontier models (**Google AI Studio**, **OpenAI**, **Anthropic**, **OpenRouter**, **Groq**, **Mistral**, **NVIDIA NIM**, or **Custom**)? Plug your key in without worry. Your API key is encrypted on-device with **Android Keystore (AES-256-GCM)**, never leaves your device except directly to your chosen provider over strict TLS (`https://` / `wss://` only), and never passes through any developer server.
- **Zero Telemetry & Local-Only Storage**:
  - No developer backend, no cloud sync, no ads, no trackers.
  - Dictation history and ₹ usage stats are encrypted locally on-device with Android Keystore.
  - Cloud backup and device-to-device data extraction are disabled (`allowBackup="false"`).
  - Main app screen is protected with `FLAG_SECURE`, and clipboard operations are flagged as sensitive.

---

## Features

- **Floating Edge Pill**: Docked beside your screen edge with a fluid grainy Google-color aurora animation, 50% compact center emblem, and stable keyboard anchoring.
- **Tap to Dictate / Long-Hold for 5 Tones**: Polish, Professional, Casual, Compact, and Elaborate radial orbit menu.
- **Expandable Providers in the Models Tab**:
  - **Live Transcribe Providers**: Google AI Studio, OpenAI, Groq, Mistral, NVIDIA NIM, Local (On-Device), plus Custom OpenAI-compatible endpoints.
  - **Phrase Rewrite & 5-Tone Providers**: Reuses your voice provider by default, or check **"Use a different provider for Rewrite"** to pick a separate provider (including **Anthropic** and **OpenRouter**) with its own encrypted API key.
  - **Thinking Effort Controls**: Configurable `Auto / Minimal / Low / Medium / High` on both Voice and Rewrite panels.
- **Transparent ₹ INR Pricing & Usage Tab**:
  - Per-model INR cost estimates directly inside every dropdown and Home glance card (using an editable offline conversion rate — zero network calls).
  - **Usage** tab with **Today / This Month / All Time** filters, live **₹1 progress bar**, **Every ₹1 Used** milestone ledger, and per-model breakdown.

### Built-In Mobile-Compatible Local Models (Free ₹0)

**On-Device Speech-to-Text (`sherpa-onnx`):**
| Model | Rating | RAM | Storage | Notes |
|---|---|---|---|---|
| **Zipformer Live EN** | 4.5 / 5 | ~160 MB | 55 MB | True word-by-word live streaming (English) |
| **Moonshine Tiny EN** | 4.3 / 5 | ~120 MB | 29 MB | Ultra-light & fast English |
| **Moonshine Base EN** | 4.7 / 5 | ~260 MB | 106 MB | Best speed/accuracy balance (English) |
| **NVIDIA Parakeet TDT 0.6B** | 4.9 / 5 | ~720 MB | 466 MB | Top near-cloud accuracy (English + 25 EU) |
| **Whisper Base Multilingual** | 4.4 / 5 | ~380 MB | 198 MB | 99 languages (English, Hindi, Telugu, Hinglish) |
| **Whisper Small Multilingual** | 4.7 / 5 | ~780 MB | 610 MB | Best Hinglish & Indian accents |

**On-Device Rewrite & 5-Tone LLMs (`MediaPipe tasks-genai`):**
| Model | Rating | RAM | Storage | Notes |
|---|---|---|---|---|
| **SmolLM 135M Instruct** | 3.8 / 5 | ~280 MB | 159 MB | Lightest quick grammar/punctuation cleanup |
| **Qwen2.5 0.5B Instruct** | 4.4 / 5 | ~750 MB | 521 MB | Best compact 5-tone & multilingual editor |
| **TinyLlama 1.1B Chat** | 4.2 / 5 | ~1.4 GB | 1.07 GB | Fast English message editor |
| **Qwen2.5 1.5B Instruct** | 4.8 / 5 | ~2.0 GB | 1.49 GB | Flagship offline 5-tone & Hinglish quality |

---

## Installing on Android

> **Why not tap the APK directly from Downloads?**
> Because VoiceFlow uses Android's `AccessibilityService` to type dictated text into any app's text box, Google Play Protect's **Enhanced Fraud Protection** blocks direct sideloading of Accessibility APKs from browsers/Downloads on Android 13+. Use **Shizuku** (no PC needed) or **USB ADB** instead.

### Option 1: Install Directly on Phone via Shizuku (Recommended — No PC Required)

Installing through **Shizuku** uses Android's Wireless Debugging (`shell` UID) — the exact same trusted path as `adb install` — so Play Protect won't block it and Android's "Restricted setting" lock for Accessibility is avoided cleanly.

1. Install **Shizuku** (from Play Store or [GitHub](https://github.com/RikkaApps/Shizuku/releases)) and a Shizuku-compatible installer such as **Install with Options** or **InstallerX**.
2. Enable **Developer options** on your phone (*Settings → About phone → tap Build number / OS version 7 times*).
3. Inside **Developer options**, enable **Wireless debugging** (on Xiaomi/HyperOS, also keep **USB debugging (Security settings)** / **Install via USB** enabled).
4. Open **Shizuku → Pairing**, pair once using the Wireless Debugging pairing code, then tap **Start**.
5. Download the latest `VoiceFlow-*.apk` from [GitHub Releases](https://github.com/sireesh0204-stack/VoiceFlow/releases).
6. Open the APK with **Install with Options** (or **InstallerX**) and tap **Install**.
7. Open **VoiceFlow**, grant **Microphone** and **Accessibility** permissions, and either download a **Local (On-Device)** model or enter your own provider API key in the **Models** tab.

### Option 2: Install via PC (USB ADB)

```bash
adb install -r VoiceFlow-v1.0.3.apk
```

---

## Building from Source

VoiceFlow targets `arm64-v8a` Android devices (`minSdk 26`, `compileSdk 35`, JDK 17).

1. Download the prebuilt `sherpa-onnx` Android AAR into `app/libs/sherpa-onnx-2.0.4.aar`:
   ```bash
   curl -L -o app/libs/sherpa-onnx-2.0.4.aar \
     https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar
   ```
2. Build & run unit tests:
   ```bash
   ./gradlew testDebugUnitTest assembleRelease
   ```
