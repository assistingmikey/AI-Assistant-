# Android app

The Android project lives in `android/`. It wraps the hosted assistant web experience in an Android WebView and provides a native bridge for Android-only capabilities.

## Current Android capabilities

- Opens supported apps such as YouTube, Instagram, WhatsApp and WhatsApp Business.
- Requests microphone, location and notification runtime permissions from Android.
- Provides a foreground wake-word listening service after the user enables it and grants microphone access.
- Speaks replies using Android text-to-speech.
- The hosted web interface can attach images, PDFs and small text files to a user-submitted model turn; attachment bytes are not stored in chat history.
- Reads media-session state through Android's notification-listener permission for BitChord integration.
- Provides an optional Accessibility service for limited, visible Instagram UI interactions. Label matching is exact and guarded; the service does not press Send, Share, Post, Delete, Call or Follow controls.
- Shows special-access settings separately for Accessibility and notification-listener access.

## Build

GitHub Actions builds a debug APK on pushes to `main` and on pull requests that change Android sources or the APK workflow. Download the `ai-assistant-debug-apk` artifact from a successful run.

## Not yet complete

- The current Android shell loads the hosted assistant web app; the larger Rust/Tauri assistant archive is not integrated into this repository.
- Instagram chat preparation is limited: the exact contact row must already be visible in the Messages inbox; the app can open it and fill a clearly identified message/reply field. It does not search arbitrary profiles or press Send. Real-device verification is still required.
- Full phone automation, calls, PC pairing and TV control are not complete in this Android wrapper.
- Automated APK build success does not prove that permissions, wake-word reliability, background behaviour or accessibility controls work on every physical device. Real-device acceptance testing is still required.

## Privacy and safety

- Runtime permissions are requested through Android's own permission dialogs.
- Accessibility and notification-listener access require separate, explicit user action in Android Settings.
- Background listening is opt-in and uses a persistent Android foreground-service notification with a Stop action.
- Never commit API keys, passwords or signing credentials to the public repository.
