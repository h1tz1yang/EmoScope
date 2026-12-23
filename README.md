# EmoScope 心镜 6.4

<p>
  <a href="https://github.com/h1tz1yang/EmoScope/actions/workflows/android-ci.yml"><img src="https://github.com/h1tz1yang/EmoScope/actions/workflows/android-ci.yml/badge.svg?branch=master" alt="Android CI"></a>
  <img src="https://img.shields.io/badge/version-6.4-0F766E" alt="Version 6.4">
  <img src="https://img.shields.io/badge/API-24%E2%80%9336-334155" alt="Android API 24 to 36">
  <img src="https://img.shields.io/badge/Java-11-475569" alt="Java 11">
</p>

[简体中文](README.zh-CN.md)

EmoScope is a local-first Android emotion journaling and reflection app redesigned around a dual-theme **Tidal State** UI (Morning Mist light mode / Deep Ocean dark mode). No API key is needed to start: slide the breathing orb to log how you feel right now, speak or capture facial cues, and review patterns in Rhythm.

<p>
  <img src="screenshots/tidal/now_light.png" alt="Now (light mist): breathing fluid orb, spectrum slider, and three entries" width="31%">
  <img src="screenshots/tidal/rhythm_light.png" alt="Rhythm (light): spectrum distribution chart, stats, and 30-day local memory" width="31%">
  <img src="screenshots/tidal/care_light.png" alt="Care (light): mindful breathing, journal, gratitude, and badges" width="31%">
</p>
<p>
  <img src="screenshots/tidal/now_dark.png" alt="Now (deep ocean): breathing fluid orb, spectrum slider, and three entries" width="31%">
  <img src="screenshots/tidal/rhythm_dark.png" alt="Rhythm (dark): spectrum distribution chart, stats, and 30-day local memory" width="31%">
  <img src="screenshots/tidal/care_dark.png" alt="Care (dark): mindful breathing, journal, gratitude, and badges" width="31%">
</p>

> Screenshots above show **synthetic demo data** (12 entries across 7 days, including a demo journal note) captured inside an isolated emulator; production code contains no demo-data seeder.

> For architecture, executor isolation, consent/epoch cancellation, and 16 KB page-size findings, see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) (Chinese).

## Features

- **Now (Live Canvas)**: Custom Canvas breathing petal orb (`MoodOrbView`) that shifts smoothly across a 5-state spectrum and respects reduced-motion settings. Slide to preview and tap **Log now**, or use the three frosted glass entries—Quick Record, Hold to Talk, and Face Cues. Voice discards cancelled gestures; tap the top-right avatar to open grouped Settings & Privacy.
- **Rhythm (Trends & Timeline)**: Vertical range/dot distribution chart (`MoodSpectrumChartView`) with one-tap toggle to a smooth line trend, tabular-numeral summary stats, 30-day on-device memory keywords, date/mood filters, entry details, and TXT / CSV / Markdown exports.
- **Care (Mindfulness & Progress)**: Spotlight breathing card (3 / 5 / 10 min Box & 4-7-8 exercises), balanced Journal and Gratitude tiles, ring-based level progress with a 12-badge grid, and a restrained SOS support entry.
- **Backup & Restore**: JSON backups store records rather than all app preferences. Restore reads the newest JSON file in `Downloads/心镜`, falling back to `Downloads/EmoScope` if absent or empty, appends the batch (duplicate imports create duplicates), defaults missing legacy `positive` fields to `1`, and rolls back the whole transaction on failure.
- **SOS support**: Starts with a cancellable countdown. After the countdown, sending an SMS requires choosing a breathing step and explicitly confirming the send (with a saved emergency contact and SMS permission). The hotline action asks before opening the system dialer. Message delivery and call connection are not guaranteed.
- **Non-diagnostic boundary**: Facial cues, speech rate, experimental physiological trends, and reference scores are for self-reflection only; they are not medical diagnoses and do not replace professional care or emergency services.

## Data Flow and Privacy Controls

- **Local storage**: Mood records stay in a local SQLite database. API keys and emergency contacts are protected with Android Keystore. No API key is bundled with the app.
- **Exports and platform services**: Exported files may contain journal entries and notes—store them carefully. Clearing app data does not recall files already exported or shared. Camera frames are processed on-device. Whether system speech recognition uses the network depends on the device and recognition provider.
- **Optional AI (DeepSeek)**: Defaults to `deepseek-flash`. In My Space → Optional AI Settings, save your own key first, then separately enable and confirm data sharing before any request is sent. Once consented, DeepSeek may receive transcripts, text submitted for interpretation, facial and physiological cues, and minimal required context; weekly reflections may include a summary and up to three entry excerpts.
- **Revoking access**: Turn off the consent switch to revoke at any time; clearing or replacing the key resets consent. Revocation cancels active requests and queued retries, though it cannot recall data already sent.

## Build and Run

Requires Android 7.0 (API 24) or newer; compile and target SDK are 36. The verified Windows setup uses JDK 21 and the project Gradle wrapper. Set `JAVA_HOME` and `ANDROID_HOME`, install the SDK, platform-tools, and emulator, and create a dedicated test AVD named `EmoScopeTest`. If your toolchain has trouble with non-ASCII paths, copy the build-required sources and scripts to an ASCII-only folder first. Resolve dependencies before adding `--offline`.

~~~powershell
.\gradlew.bat testDebugUnitTest assembleDebug lintDebug
$env:ANDROID_ADB_SERVER_PORT = "5041"
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
& $adb -P 5041 start-server
Start-Process "$env:ANDROID_HOME\emulator\emulator.exe" -ArgumentList "-avd EmoScopeTest -port 5580 -read-only -no-window -no-snapshot -no-audio -gpu swiftshader_indirect" -WindowStyle Hidden
& $adb -P 5041 -s emulator-5580 wait-for-device
while ((& $adb -P 5041 -s emulator-5580 shell getprop sys.boot_completed) -ne "1") { Start-Sleep -Seconds 2 }
& $adb -P 5041 -s emulator-5580 install -r app\build\outputs\apk\debug\app-debug.apk
& $adb -P 5041 -s emulator-5580 shell am start -n com.example.emoscope/.MainActivity
~~~

Use ADB screenshots when running headless; omit `-no-window` for interactive testing. Stop the instance with `& $adb -P 5041 -s emulator-5580 emu kill`.

## Verification and Known Limits

- **Verified**: In an isolated ASCII-only build directory (JDK 21 / Gradle 8.13), offline checks passed with **120 JVM unit tests passing** (38 classes, 0 failed, 0 skipped), a debug APK build, and Lint at **0 errors / 358 warnings** (down 93 from 451 baseline, with zero rules suppressed). Emulator checks covered the Tidal State 3-tab shell and avatar-opened Settings, light/dark demo captures, spectrum/line chart toggle, 320×560 dp 1.5×/2.0× font scrolling, empty states, process-death restoration, Privacy Center, static reduced-motion rendering, and SOS countdown cancellation. Backup rollback, crash-log redaction, and SOS throttling were verified via unit tests and fakes.
- **CI workflow**: [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) runs tests, Lint, and debug builds on JDK 21 / Gradle 8.13 without relying on the gitignored wrapper JAR (YAML validated locally; not yet run on GitHub).
- **Not verified / limits**: The manifest locks portrait orientation, so landscape was not tested. Physical-device speech recognition, real camera capture and accuracy, cross-device restore, live external AI responses, and real SMS or phone calls remain untested. Two `arm64-v8a` native libraries (`libmediapipe_tasks_vision_jni.so` from MediaPipe `0.10.14` and `libimage_processing_util_jni.so` from CameraX `1.3.1`) are 4 KB aligned and require future dependency evaluation and 16 KB device regression testing. Android storage restrictions may affect access to Downloads, and the local SQLite database is not separately full-database encrypted. Physical-device regression testing is still needed before release.
