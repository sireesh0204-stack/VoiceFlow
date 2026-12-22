# Google Play Console Internal Testing Guide (VoiceFlow)

Using **Google Play Console Internal Testing** gives your APK a Google Play-verified signature, so it installs cleanly on your **Redmi Turbo 5** straight from the Google Play Store with **zero Play Protect sideload blocks**.

- **Application ID:** `dev.sireesh.voiceflow`
- **Version:** `1.0.2` (`versionCode = 2`)
- **Signed Bundle (AAB):** `dist/VoiceFlow-v1.0.2-play-release.aab`

---

## Step 1 — Create the App in Play Console
1. Open [Google Play Console](https://play.google.com/console) and click **Create app**.
2. Set:
   - **App name:** `VoiceFlow`
   - **Default language:** English
   - **App or game:** App
   - **Free or paid:** Free
3. Accept the declarations and click **Create app**.

## Step 2 — Upload the Signed `.aab` to Internal Testing
1. In the left menu, go to **Test and release → Testing → Internal testing**.
2. Click **Create new release**.
3. Keep **Google Play App Signing** enabled (default).
   - Your existing `keystore/voiceflow-release.jks` becomes your **Upload Key** — back it up somewhere safe.
4. Drag and drop `D:\Mobile Projects\VoiceFlow\dist\VoiceFlow-v1.0.2-play-release.aab`.
5. Click **Next → Save and publish** (no lengthy Play Store review required for Internal Testing — usually live within **2–5 minutes**).

## Step 3 — Add Yourself as a Tester & Install on Redmi Turbo 5
1. On the **Internal testing** page, open the **Testers** tab.
2. Click **Create email list**, add the Google account email used in the Play Store on your **Redmi Turbo 5**, and click **Save**.
3. Copy the **How testers join your test** opt-in link (`https://play.google.com/apps/internaltest/...`).
4. Open that link on your **Redmi Turbo 5**, tap **Accept invite**, and tap **Download it on Google Play**.

---

## Copy-Paste Answers for App Content (if prompted later for Closed/Production)
- **Data Safety:** *"Does your app collect or share any of the required user data types?"* → **No** (no developer server, analytics, or ads; keys and history are stored locally encrypted with Android Keystore AES-256-GCM; direct TLS calls go only to the user's own BYOK endpoint).
- **Privacy Policy:** Host `PRIVACY_POLICY.md` at a public URL (e.g., GitHub Gist or GitHub Pages) and paste the link.
- **AccessibilityService Declaration:** Used strictly to detect editable text fields / IME visibility for the floating dictation pill and insert user-initiated dictated or rewritten text at the cursor. Skips password fields and never harvests screen content.
- **Foreground Service (`microphone`):** Used solely while the user actively records speech after tapping the floating pill; stops immediately on tap.
- **Target API Note:** Internal Testing accepts `targetSdk = 35`. If you later promote to Production and Play Console requires API 36, install `platforms;android-36` and update `targetSdk = 36` in `app/build.gradle.kts`.
