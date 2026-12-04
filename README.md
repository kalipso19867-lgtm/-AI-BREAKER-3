# Free Claude Code Mobile

Android launcher and embedded WebView for the OpenCode installation already present in Termux → Ubuntu.

## What it does

- Starts `proot-distro login ubuntu -- /root/.opencode/bin/opencode web --hostname 127.0.0.1 --port 4096` through Termux's RUN_COMMAND service.
- Waits for the local web UI on `http://127.0.0.1:4096`.
- Opens that UI inside the APK's WebView.

The app reuses the user's existing Termux Ubuntu installation, OpenCode binary, provider configuration, and credentials. It does not duplicate or reinstall them.

## One-time Termux setup

1. Keep Termux installed, with the Ubuntu distribution and OpenCode at `/root/.opencode/bin/opencode`.
2. In Termux, open `~/.termux/termux.properties` and set `allow-external-apps=true`.
3. Restart Termux.
4. Install and open this APK, then tap **ЗАПУСТИТЬ ДВИЖОК**.

If Android/Termux denies the command, check Termux's external-apps setting and grant the RUN_COMMAND permission if Android displays a prompt.

## Limits

This is an APK-controlled launcher and embedded UI, not a fully standalone Linux distribution. Termux remains the runtime provider. Claude Code itself is a terminal CLI; the embedded graphical interface is OpenCode Web. FCC's separate Python server is not bundled or started by this APK.

Do not commit API keys or provider credentials to this repository.
