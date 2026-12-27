# Jarvis Friday

A clean, modular native Kotlin Android AI assistant featuring dual personas (**JARVIS** & **FRIDAY**), neural Hindi/Hinglish voices, continuous hands-free listening, Floating Edge-Glow Orb overlay, real AI dual-agent discussions, full Accessibility automation, and everyday offline smart tools.

## Tech Stack
- **Language**: Kotlin 1.9.24
- **Build**: Gradle 8.7, AGP 8.4.2, Java 17
- **Target**: `minSdk 26`, `compileSdk 34`, `targetSdk 34` (Android 14+ ready)
- **UI**: Pitch-black AMOLED Material 3 XML + ViewBinding + custom animated Canvas `OrbView`
- **Networking**: OkHttp 4.12 (100% free backend; optional Groq API key)

## Core Features
1. **Dual AI Personas & Neural Voices**
   - **JARVIS** (male Hindi grammar, electric cyan `#00E5FF`, witty & sharp)
   - **FRIDAY** (female Hindi grammar, rose-pink `#FF4D8D`, warm & caring)
   - Primary free backend: `POST https://morep4160-alt--jarvis-friday-live-api.us-east.modal.run/chat` (`reply` + edge-tts `audio_b64` MP3 via `MediaPlayer`, fallback to Android `hi-IN` TTS)
   - Optional Groq API key field in Settings (`openai/gpt-oss-120b`, `reasoning_effort: "low"`), never hardcoded
   - Zero model tags shown in chat bubbles
2. **Hands-Free Voice & Dual-Agent Discussion**
   - Continuous auto-restart voice loop in both `MainActivity` and `FloatingJarvisService`
   - Stop/sleep keywords: `"so jao"`, `"sleep"`, `"ruk jao"`, `"band ho ja"`
   - Shake-to-Wake, Power Button Wake (`ACTION_ASSIST`), Quick Settings Tile
   - Dual-Agent Discussion: Jarvis gives practical advice via AI, then Friday reads Jarvis's reply and responds directly back
3. **Full Android Automation**
   - `AppScanner` with fuzzy matching and Devanagari aliases
   - `JarvisAccessibilityService` with `RiskGate` safety checks (read screen, tap, scroll, type, home, screenshot, lock, notifications, quick settings)
   - WhatsApp voice send (keyword or in-app) with mandatory confirmation before tapping Send
   - YouTube search + auto-tap first result, Shorts/Reels direct launch (`reel/reels/real/short/shorts`), `agla`/`pichla` swipe
   - Offline device controls: flashlight, volume, Wi-Fi/Bluetooth/Brightness panels, alarms, timers, media, battery % & °C, storage, network, time/date
4. **Smart Everyday Tools**
   - Persistent Long-Term Memory (auto-injected into every AI prompt)
   - Voice Notes & Scripts, Expenses/Kharcha Tracker (₹ total), To-Do/Shopping List, Daily Habit Streaks, Countdown Days
   - Google Maps Navigation (`"rasta dikhao"`), Emergency Mode (saved contact or `112`), Bhopal Weather & Daily Briefing (`wttr.in`), Currency Converter (`open.er-api.com`), Discount/GST math, Clipboard Magic, Password Generator, Sleep Timer, Coin/Dice, Keep Screen On, Low/Full Battery voice alerts

## GitHub Actions CI
Every push to `main`/`master` triggers [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) to build and upload `app-debug.apk`.
