# Privacy Policy for VoiceFlow

**Effective Date:** December 22, 2026  
**App Package:** `dev.sireesh.voiceflow`

VoiceFlow is a personal, bring-your-own-key (BYOK) voice dictation utility designed with privacy and security first.

## 1. Zero Developer Data Collection
VoiceFlow has **no developer backend, no analytics, no advertising SDKs, and no crash-reporting trackers**. The developer does not collect, store, sell, or share any personal data, audio recordings, transcripts, or API keys.

## 2. On-Device Encrypted Storage
- Your **API keys** and **local dictation history** (last 20 items) are encrypted on your device using **Android Keystore AES-256-GCM**.
- Cloud backup and device-to-device data transfer are disabled (`android:allowBackup="false"`, `data_extraction_rules.xml`, and `backup_rules.xml`).
- You can delete your API keys or clear your dictation history at any time inside the app.

## 3. Direct User-Configured AI API Requests
When you actively tap the floating microphone or trigger a tone rewrite:
- Audio or selected text is sent **directly from your device** over **strict TLS 1.2/1.3 (HTTPS/WSS)** to the AI endpoint you configured (for example, Google AI Studio `generativelanguage.googleapis.com`) using your own API key.
- VoiceFlow blocks cleartext `http://` requests to remote endpoints and does not follow HTTP redirects.
- Those requests are governed by the privacy policy of the AI provider whose API key you chose to enter.

## 4. AccessibilityService API Disclosure
VoiceFlow uses Android's `AccessibilityService` API (`VoiceFlowAccessibilityService`) solely to:
1. Detect when the soft keyboard or an editable text field is active so the floating VoiceFlow pill can appear above the keyboard.
2. Insert or refine **user-initiated** dictated text at the cursor in the active text field.

VoiceFlow **never** reads or transmits screen contents in the background, **never** logs keystrokes, and strictly **skips password fields** and its own API key input field.

## 5. Microphone & Clipboard
- The **Microphone** (`RECORD_AUDIO`) is used only during an active foreground dictation session started by your tap, and stops immediately when you tap stop.
- On Android 13+, temporary clipboard fallbacks are flagged as sensitive (`EXTRA_IS_SENSITIVE`).

## 6. Contact
If you have questions about this privacy policy, open an issue in the VoiceFlow repository.
