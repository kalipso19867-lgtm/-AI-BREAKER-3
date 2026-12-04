# Free Claude Code Mobile

Android companion app for connecting to an existing [Free Claude Code (FCC)](https://github.com/Alishahryar1/free-claude-code) server.

## Build APK

Open **Actions → Build Free Claude Code Android APK → Run workflow**. The APK is published as the workflow artifact.

## Use

1. Install the APK on Android.
2. Start FCC on a computer or server with `fcc-server`.
3. Make the FCC Admin UI reachable from the phone (same Wi-Fi or public HTTPS endpoint).
4. Enter the FCC server URL in the app and tap **Подключиться**.
5. Use **API DOCS** to open the server API documentation.

## Important

This APK is an Android client, not a bundled Linux environment. It does not contain Claude Code, Codex, OpenCode, provider models, or the FCC Python server. Those components run on the connected FCC host. Provider availability and free-tier limits are controlled by each provider.

Never put provider API keys in this repository. Configure them in the FCC server's Admin UI.

FCC is an independent open-source project and is not affiliated with Anthropic. See the upstream project and its AGPL-3.0-only license: https://github.com/Alishahryar1/free-claude-code
