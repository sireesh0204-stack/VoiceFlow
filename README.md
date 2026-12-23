# VoiceFlow

A free, privacy-first, **zero-Accessibility** Android alternative to Wispr Flow for live voice dictation, tone rewriting, full-article summarization, and pinned clipboard management. Run it **100% offline at ₹0 cost using local on-device models**, or bring your own paid frontier model API keys with **zero developer servers, zero middlemen, zero analytics, and zero data collection**.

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

- **Zero-Accessibility Voice Keyboard (`InputMethodService`)**: Fluid grainy Google-aurora 3D mic pill docked at the bottom center, large scrollable live-transcript preview in the center, and all 5 dark-glare action pills across the top bar (**Polish**, **Pro**, **Casual**, **Summarize**, **Clipboard**).
- **Native Selection Menu & Full-Article Share Sheet**: Highlight text in any app → tap **VoiceFlow** (`ACTION_PROCESS_TEXT`), or **Share** any browser/Reddit/Medium/Substack article → **Summarize with VoiceFlow** (`ACTION_SEND`) for a 1-line TL;DR + bullet points (including scrolled-off text).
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

## Installing on Android (Direct APK — Zero Accessibility, 100% Bank-Safe)

VoiceFlow uses **zero `AccessibilityService` permissions** — it runs via official Android APIs:
1. **VoiceFlow Voice Keyboard (`InputMethodService`)** — tap Android's keyboard switch icon to dictate, rewrite (`Polish`, `Pro`, `Casual`), summarize, or paste from your scrollable pinned Clipboard Vault in any app.
2. **Text Selection Menu (`ACTION_PROCESS_TEXT`)** — highlight text anywhere and tap **VoiceFlow** right inside Android's Copy/Paste popup.
3. **Share Sheet (`ACTION_SEND`)** — tap **Share → Summarize with VoiceFlow** in Chrome / Brave / Edge / Firefox / Reddit / Medium to fetch and summarize the full article (including scrolled-off text).

Because there is no `AccessibilityService`, **VoiceFlow installs directly from Downloads on Android** (no Play Protect Enhanced Fraud Protection block, no ADB, no Shizuku) and **works cleanly alongside banking and UPI apps**.

### Option 1: Direct APK Download (Recommended)
1. Download the latest `VoiceFlow-*.apk` from [GitHub Releases](https://github.com/sireesh0204-stack/VoiceFlow/releases).
2. Tap the downloaded APK and install it directly.
3. Open **VoiceFlow**, grant **Microphone** permission, and enable **VoiceFlow Voice Keyboard** in Android keyboard settings.
4. Download a **Local (On-Device)** model or enter your own API key in the **Models** tab.

### Option 2: Install via PC (USB ADB)

```bash
adb install -r VoiceFlow-v1.0.5.apk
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
