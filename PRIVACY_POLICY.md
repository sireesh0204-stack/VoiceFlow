# Privacy Policy for VoiceFlow

**Effective Date:** December 22, 2026  
**App Package:** `dev.sireesh.voiceflow`

VoiceFlow is a privacy-first voice dictation and phrase-rewriting utility that runs **100% offline with local on-device models**, or optionally with your own Bring-Your-Own-Key (BYOK) cloud API provider.

## 1. Zero Developer Data Collection
VoiceFlow has **no developer backend, no analytics, no advertising SDKs, and no crash-reporting trackers**. The developer does not collect, store, sell, or share any personal data, audio recordings, transcripts, or API keys.

## 2. On-Device Encrypted Storage & Offline Mode
- **Completely Offline Local Mode:** When you select **Local (On-Device)** models and download the open weights once (from GitHub Releases or Hugging Face over HTTPS into app-private storage), all speech-to-text transcription and phrase rewriting execute **100% offline on your device** with zero network requests.
- Your **API keys**, **local dictation history** (last 20 items), and **usage stats** are encrypted on your device using **Android Keystore AES-256-GCM**.
- Cloud backup and device-to-device data transfer are disabled (`android:allowBackup="false"`, `data_extraction_rules.xml`, and `backup_rules.xml`).
- You can delete downloaded local models, API keys, dictation history, or usage stats at any time inside the app.

## 3. Optional User-Configured Cloud AI API Requests
Only if you choose a cloud provider (such as Google AI Studio, OpenAI, Anthropic, OpenRouter, Groq, Mistral, NVIDIA NIM, or a custom endpoint) and actively tap the floating microphone or trigger a tone rewrite:
- Audio or selected text is sent **directly from your device** over **strict TLS 1.2/1.3 (HTTPS/WSS)** to the AI endpoint you configured (for example, Google AI Studio `generativelanguage.googleapis.com`) using your own API key.
- VoiceFlow blocks cleartext `http://` requests to remote endpoints and does not follow HTTP redirects.
- Those requests are governed by the privacy policy of the AI provider whose API key you chose to enter.

## 4. Zero AccessibilityService & Native Android Hooks
VoiceFlow **does NOT request `BIND_ACCESSIBILITY_SERVICE`** and does NOT draw overlays on top of other apps. Instead, it uses only user-initiated standard Android APIs:
1. **VoiceFlow Voice Keyboard (`InputMethodService`)** — active only when you explicitly switch to it, inserting dictated/rewritten text via `InputConnection` and strictly skipping password fields.
2. **Text Selection Menu (`ACTION_PROCESS_TEXT`)** — processes only the text you explicitly highlight and send to VoiceFlow.
3. **Share Sheet (`ACTION_SEND`)** — summarizes only the URL or text you explicitly share to VoiceFlow (fetching public HTTPS URLs directly from your device).

VoiceFlow **never** reads screen contents in the background, **never** logs keystrokes, and is safe to use alongside banking and UPI apps.

## 5. Microphone & Clipboard
- The **Microphone** (`RECORD_AUDIO`) is used only during an active foreground dictation session started by your tap, and stops immediately when you tap stop.
- On Android 13+, temporary clipboard fallbacks are flagged as sensitive (`EXTRA_IS_SENSITIVE`).

## 6. Contact
If you have questions about this privacy policy, open an issue in the VoiceFlow repository.
