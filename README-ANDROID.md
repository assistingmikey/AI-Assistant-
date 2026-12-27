# AI Assistant Android wrapper

The Android project lives in `android/`. It wraps the existing GitHub Pages assistant in an Android WebView and adds a small native bridge for launching YouTube, Instagram, WhatsApp and WhatsApp Business. It also requests Android location permission when the web app asks for geolocation.

## Build

GitHub Actions builds a debug APK on pushes to `main` and can also be started manually from the Actions tab. Download the `ai-assistant-debug-apk` artifact from a successful run.

## Important limitations

- This starter project has not yet been built and tested on a physical device.
- It launches supported apps; it does not yet automate actions inside them or open a particular person's chat.
- Location access depends on Android permission and device location being enabled.
- Keep API keys out of public source code.
