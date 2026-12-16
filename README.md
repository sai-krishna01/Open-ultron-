# OpenUltron for Android (v1.2.0)

Native Android voice AI assistant inspired by [OpenUltron](https://github.com/codeWithNitish01/OpenUltron), featuring a live animated Neural Orb HUD, hands-free voice pipeline with system voice popup fallback, sub-second local fast-path commands, on-device privacy redaction, approval-gated actions, local Room memory, Built-in Gemini (Firebase AI Logic), and a **Custom Brain Studio** with native Gemini REST + live model auto-discovery for free third-party API keys.

## Download Installable APK from GitHub

Every push to `main` (or manual run in **Actions → Build & Publish OpenUltron Android APK**) automatically builds and publishes **`OpenUltron-android.apk`**:

1. Push this project to GitHub using the **Push to GitHub** option in AI Studio.
2. Wait ~2–3 minutes for the **Build & Publish OpenUltron Android APK** GitHub Action to complete.
3. Open your repository's **Releases** page and tap **`OpenUltron-android.apk`** to download directly to your Android phone.
4. Open the downloaded file on Android and allow installation from your browser/files app.

> **Note for GitHub-built APKs:** If your repository export omits `app/google-services.json`, local commands, memory, reminders, and privacy shield work immediately out of the box, and you can plug any free API key into the **Brain** tab (or add your `google-services.json` content as a GitHub Actions secret named `GOOGLE_SERVICES_JSON`).

You can also export the APK immediately inside AI Studio via **Settings / Export → Generate APK** (which bundles `app/google-services.json` automatically).

## Custom Brain & Free API Keys

Open the **Brain** tab inside the app (or tap the active brain badge in the HUD header) to switch between:

- **Built-in Gemini** — Keyless via Firebase AI Logic (`gemini-4-hydrogen` with `gemini-3.5-flash-lite` failover)
- **Gemini Custom Key** — Native Gemini REST API (`gemini-3.8-flash`, `gemini-3.1-flash-lite`, `gemini-2.5-flash-lite`, plus live model auto-discovery)
- **OpenRouter (`openrouter/free`)** — Auto-router across active free models (`sk-or-v1-...` key from `openrouter.ai/keys`)
- **Groq Cloud (Free)** — `gsk_...` key from `console.groq.com/keys`
- **Cerebras (Free)** — `csk-...` key from `cloud.cerebras.ai` (`gpt-oss-120b`, `qwen-3.8-27b`)
- **NVIDIA NIM (Free)** — `nvapi-...` key from `build.nvidia.com`
- **Custom / Local Ollama** — Any OpenAI-compatible server or local Ollama instance

All user-entered keys are encrypted on-device with AES-256 via Android Keystore.
