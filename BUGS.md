# VoiceFlow Bug Log & Must-Not-Break Invariants

Bugs discovered during live device testing and `Claude Opus 5.5` Final Review of commit `b25e5ed`.

---

## VF-001: Missing Launcher Icon (`CATEGORY_LAUNCHER` typo)
- **Symptom:** App installed cleanly (`com.voiceflow.app`) but never appeared as a launchable app icon in the launcher drawer.
- **Root Cause:** `AndroidManifest.xml` used `android.intent.category.CATEGORY_LAUNCHER` instead of `android.intent.category.LAUNCHER`, and `accessibility_service_config.xml` had no `android:settingsActivity`.
- **Fix Commit:** `8ee6798`.
- **Must-not-break:** `MainActivity` intent-filter MUST declare `<category android:name="android.intent.category.LAUNCHER" />` and `accessibility_service_config.xml` MUST set `android:settingsActivity="com.voiceflow.app.ui.MainActivity"`.

## VF-002: `ForegroundServiceDidNotStartInTimeException` on Unconfigured First Tap
- **Symptom:** Tapping the floating orb without `RECORD_AUDIO` or an API key crashed the app/accessibility process.
- **Root Cause:** Companion methods called `startForegroundService()`, then `DictationForegroundService` took early-return error paths calling `stopSelf()` before `startForeground()`.
- **Fix Commit:** `8ee6798`.
- **Must-not-break:** Validate mic permission and API config in `DictationForegroundService` companion methods BEFORE calling `startForegroundService()`, AND always call `promoteToForeground()` unconditionally at the start of `onStartCommand` paths invoked via `startForegroundService()`.

## VF-003: `MissingForegroundServiceTypeException` on Android 14/15 Orbit Rewrites
- **Symptom:** Rewriting existing text via the 5-button orbit menu crashed on Android 14/15 (`targetSdk 35`) because `startForeground(..., 0)` passed `FOREGROUND_SERVICE_TYPE_NONE`.
- **Root Cause:** `DictationForegroundService` only declared `microphone` type and passed `0` when `isMicActive = false`.
- **Fix Commit:** `8ee6798`.
- **Must-not-break:** Manifest declares `android:foregroundServiceType="microphone|shortService"`, `promoteToForeground` passes `FOREGROUND_SERVICE_TYPE_SHORT_SERVICE` on API 34+ when `!isMicActive`, and `onTimeout()` stops cleanly.

## VF-004: Stale WebSocket Callbacks Overwriting State / Stuck Listening Overlay
- **Symptom:** Late `onMessage` / `onClosed` frames after Stop or Cancel could flip `Processing`/`Idle` back into `Listening`, cause duplicate commits, or pin the overlay active forever.
- **Root Cause:** Engines did not gate callbacks on `closed.get()`, `DictationForegroundService` did not check `engine === activeEngine` or clear `activeEngine` before awaiting finalize, and server-initiated closes (`1000`/`GoAway`) were silently ignored.
- **Fix Commit:** `8ee6798`.
- **Must-not-break:** Gate all WebSocket callbacks on `!closed.get()`, clear `activeEngine = null` before awaiting finalize, ignore callbacks from non-active engines, and report unexpected server closes while `!finishing`.

## VF-005: Cross-Field Overwrite When Focus Shifts Mid-Dictation
- **Symptom:** Switching focus to another field (or a password field) mid-dictation could overwrite that new field with the original field's baseline + live transcript.
- **Root Cause:** `VoiceFlowAccessibilityService` re-resolved the *currently focused* node on every live update instead of writing only to the baseline-pinned field; password detection only checked `node.isPassword` and missed visible/web/number password `inputType` variations.
- **Fix Commit:** `8ee6798`.
- **Must-not-break:** Pin `(pinnedNode, pinnedWindowId, pinnedViewId)` in `LiveBoxBaseline`, never write to a different field or any password `inputType` variation, and fall back to clipboard if the pinned node disappears.

## VF-006: Truncated Rewrite Data Loss & Unspaced Double-Hyphens
- **Symptom:** Long rewrites could truncate at `maxOutputTokens = 1024` and overwrite the entire field; unspaced `word--word` survived `cleanOutput`.
- **Root Cause:** `PhraseRewriteService` ignored `finishReason` and only matched spaced ` -- `.
- **Fix Commit:** `8ee6798`.
- **Must-not-break:** Reject non-`STOP` `finishReason` so original user text is preserved, keep `maxOutputTokens >= 4096`, and strip all Unicode dashes (`\u2012-\u2015`) and `-{2,}` runs.

## VF-007: Overlay Below IME & Per-Frame `RadialGradient` Allocations
- **Symptom:** Lower orbit buttons (`135°`/`90°`) and bottom `×` kill target could draw behind the soft keyboard under `TYPE_APPLICATION_OVERLAY`; `drawSoftShadow` allocated new `RadialGradient` shaders every frame while running vsync non-stop when idle.
- **Root Cause:** `FloatingOverlayManager` used `TYPE_APPLICATION_OVERLAY` instead of `TYPE_ACCESSIBILITY_OVERLAY`, and `RadialOrbitView` allocated `RadialGradient` inside `onDraw()`.
- **Fix Commit:** `8ee6798`.
- **Must-not-break:** Use `TYPE_ACCESSIBILITY_OVERLAY` when hosted by `VoiceFlowAccessibilityService`, reuse cached unit-radius shaders via `Matrix`, and throttle calm-idle redraws.

## VF-008: Whole-Field Orbit Rewrite Target Pinning (`SF1`)
- **Symptom:** Switching focus during an in-place rewrite (`replaceWholeField = true`) could overwrite a different field.
- **Root Cause:** `rewriteExistingText` did not emit `LiveBoxCommand.CaptureBaseline` before processing, and `CommitFinalText` bypassed `resolvePinnedNode` when `replaceWholeField = true`.
- **Fix Commit:** Pending SF1/SF2 commit.
- **Must-not-break:** Always emit `CaptureBaseline` before `rewriteExistingText` and resolve the pinned node (requiring non-null `viewIdResourceName` on fallback) for every `CommitFinalText`.

## VF-009: OpenAI Realtime `server_vad` Finalization Ordering (`SF2`)
- **Symptom:** Stopping OpenAI Realtime with `server_vad` could complete early on a prior turn's `completed` event or surface `input_audio_buffer_commit_empty` as an error.
- **Root Cause:** `OpenAiRealtimeTranscribeEngine` did not track the committed `item_id` after `input_audio_buffer.commit` or treat `input_audio_buffer_commit_empty` while finishing as clean completion.
- **Fix Commit:** Pending SF1/SF2 commit.
- **Must-not-break:** Match `completed.item_id == pendingFinalItemId` while finishing and treat `input_audio_buffer_commit_empty` while finishing as clean completion.
