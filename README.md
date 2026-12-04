# Free Claude Code — Standalone Android (ARM64)

This Android APK carries its own PRoot binary and Ubuntu ARM64 root filesystem. It does **not** call or require Termux. The app extracts the bundled runtime into its private app storage and starts the upstream Free Claude Code server there.

## Included runtime

- Ubuntu Base 24.04.5 arm64
- Android-compatible PRoot and loader (Termux PRoot package, prefix rewritten for this app)
- uv and Python 3.14.10
- Upstream Free Claude Code source and locked Python dependencies
- FCC server bound to 127.0.0.1:8082

On first setup, the app installs Claude Code CLI, Codex CLI and OpenCode CLI from their official vendor installers inside the private Ubuntu environment. The proprietary Claude Code binary is downloaded directly by the app on the device; it is not redistributed inside the APK.

The FCC source tree is retained at `/opt/free-claude-code` inside the app's Ubuntu rootfs. Its upstream license is AGPL-3.0-only; the source and LICENSE file are included in the installed runtime. Upstream: https://github.com/Alishahryar1/free-claude-code

## Device requirements

- Android 8.0+ (API 26+)
- ARM64 / arm64-v8a
- Approximately 1 GB of free storage recommended for extraction, Python environment, and working files
- Internet access during first setup for the CLI installers and during provider use

## Why applicationId and targetSdk are special

The Termux-built PRoot binary embeds the path `/data/data/com.termux/files/usr`. The build rewrites that string to `/data/data/com.fccapp/files/usr`, so the Android application ID must remain exactly `com.fccapp` (10 characters). Do not change it without rebuilding and patching PRoot.

PRoot executes guest binaries from app-private storage. Android 10+ applies no-execute restrictions to app-private data for apps targeting API 29+, so this sideloaded build deliberately targets API 28. It is not intended for Google Play distribution.

## Build

GitHub Actions uses a native ARM64 Ubuntu runner to build and smoke-test the Linux rootfs, then assembles the APK on an ordinary Linux runner. Trigger **Build standalone Free Claude Code Android APK** from Actions or push changes under app/scripts.

The APK is a debug-signed sideload build. For a public release, configure a private release keystore outside the repository.

## Use

1. Install the APK.
2. Open it and tap **УСТАНОВИТЬ UBUNTU + FCC + CLI**. This extracts the bundled Linux runtime and installs the coding-agent CLIs inside it; Termux is not needed.
3. Tap **ЗАПУСТИТЬ FREE CLAUDE CODE**.
4. Configure provider keys and the selected model in the local Admin panel.
5. Use the built-in browser session UI or the bundled CLI agents through the FCC launchers.
6. The Admin panel is served locally at `http://127.0.0.1:8082/admin`.

No API keys are baked into the APK. Enter them only in the local Admin UI.

## Limitations

- This is an ARM64 build; it will not run on x86-only Android devices.
- The Linux runtime is bundled in the APK, then extracted to app-private storage on first launch.
- Android may stop background processes under memory or battery pressure. Keep the app open during long agent sessions.
- Provider accounts, OAuth authorizations, and API keys still need to be configured by the user in FCC; the APK cannot supply those credentials.

## Licenses

Free Claude Code is licensed under AGPL-3.0-only by its upstream author. The complete upstream source and LICENSE are included inside the Ubuntu image. PRoot and other bundled components retain their upstream licenses and notices.
