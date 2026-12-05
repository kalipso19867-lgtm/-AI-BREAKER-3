#!/usr/bin/env bash
# Build an app-private Ubuntu ARM64 + Free Claude Code runtime.
# Must run on native ARM64 Linux so the rootfs can be executed and smoke-tested.
set -euo pipefail
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd)"
OUT_DIR="${OUT_DIR:-$REPO_ROOT/app/src/main/assets}"
WORK_DIR="${WORK_DIR:-${RUNNER_TEMP:-/tmp}/fcc-android-rootfs}"
UBUNTU_VERSION="${UBUNTU_VERSION:-26.04.1}"
FCC_COMMIT="${FCC_COMMIT:-88a00ba0388e7658b4bfe4bb36ac66418dd5ce62}"
UBUNTU_SERIES="${UBUNTU_SERIES:-26.04}"
APP_PACKAGE="${APP_PACKAGE:-com.fccapp}"
TERMUX_MIRROR="${TERMUX_MIRROR:-https://packages.termux.dev/apt/termux-main}"
mkdir -p "$OUT_DIR" "$WORK_DIR"
need() { command -v "$1" >/dev/null 2>&1 || { echo "missing host tool: $1" >&2; exit 1; }; }
for tool in curl tar gzip xz sha256sum sudo chroot python3 perl ar git; do need "$tool"; done
[ "$(uname -m)" = "aarch64" ] || { echo "native aarch64 runner required" >&2; exit 1; }
[ "${#APP_PACKAGE}" -eq 10 ] || { echo "applicationId must be 10 chars for Termux PRoot prefix rewrite" >&2; exit 1; }

ROOTFS="$WORK_DIR/rootfs"
rm -rf "$ROOTFS"
mkdir -p "$ROOTFS"
BASE_TAR="$WORK_DIR/ubuntu-base-$UBUNTU_VERSION-arm64.tar.gz"
BASE_NAME="ubuntu-base-$UBUNTU_VERSION-base-arm64.tar.gz"
BASE_URL="https://cdimage.ubuntu.com/ubuntu-base/releases/$UBUNTU_SERIES/release/$BASE_NAME"
curl -fL --retry 4 --retry-all-errors -o "$BASE_TAR" "$BASE_URL"
EXPECTED="$(curl -fsSL "https://cdimage.ubuntu.com/ubuntu-base/releases/$UBUNTU_SERIES/release/SHA256SUMS" | awk -v f="*$BASE_NAME" '$2 == f {print $1}')"
[ -n "$EXPECTED" ] || { echo "Ubuntu checksum not found" >&2; exit 1; }
echo "$EXPECTED  $BASE_TAR" | sha256sum -c -
sudo tar -xzf "$BASE_TAR" -C "$ROOTFS"

for d in dev dev/pts proc sys; do sudo mkdir -p "$ROOTFS/$d"; done
sudo mount --bind /dev "$ROOTFS/dev"
sudo mount --bind /dev/pts "$ROOTFS/dev/pts"
sudo mount -t proc proc "$ROOTFS/proc"
sudo mount --bind /sys "$ROOTFS/sys"
cleanup_mounts() {
  for d in sys proc dev/pts dev; do sudo umount -lf "$ROOTFS/$d" 2>/dev/null || true; done
}
trap cleanup_mounts EXIT

sudo rm -f "$ROOTFS/etc/resolv.conf"
sudo tee "$ROOTFS/etc/resolv.conf" >/dev/null <<'RESOLV'
nameserver 1.1.1.1
nameserver 8.8.8.8
RESOLV
sudo tee "$ROOTFS/etc/hosts" >/dev/null <<'HOSTS'
127.0.0.1 localhost
::1 localhost
HOSTS

sudo chroot "$ROOTFS" /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
  DEBIAN_FRONTEND=noninteractive LANG=C.UTF-8 TERM=dumb bash -lc '
    set -e
    apt-get update
    apt-get install -y --no-install-recommends \
      bash ca-certificates curl git openssh-client less nano procps tzdata \
      unzip xz-utils zip libatomic1 libstdc++6 build-essential pkg-config \
      libssl-dev libffi-dev libsqlite3-dev zlib1g-dev
    apt-get clean
  '

echo "Installing uv and Python 3.14.10"
sudo chroot "$ROOTFS" /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
  UV_INSTALL_DIR=/usr/local/bin UV_NO_MODIFY_PATH=1 UV_NO_PROGRESS=1 \
  bash -lc 'curl -fsSL --retry 4 --retry-all-errors https://astral.sh/uv/install.sh | sh && uv python install 3.14.10'

echo "Cloning Free Claude Code at $FCC_COMMIT"
sudo chroot "$ROOTFS" /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
  FCC_COMMIT="$FCC_COMMIT" UV_NO_PROGRESS=1 bash -lc '
    set -e
    git clone https://github.com/Alishahryar1/free-claude-code.git /opt/free-claude-code
    cd /opt/free-claude-code
    git checkout --detach "$FCC_COMMIT"
    uv sync --no-dev --locked --python 3.14.10
    uv run --no-sync fcc-server --version
    test -x .venv/bin/fcc-server
    cat > /usr/local/bin/fcc-server-android << "LAUNCHER"
#!/bin/sh
# Android diagnostic launcher: print every step and preserve Python tracebacks.
set -x
export HOST=127.0.0.1
export PORT=8082
export FCC_OPEN_BROWSER=false
export HOME=/root
export PATH=/root/.local/bin:/root/.opencode/bin:/opt/free-claude-code/.venv/bin:/usr/local/bin:/usr/bin:/bin
export PYTHONUNBUFFERED=1
export PYTHONFAULTHANDLER=1
export TMPDIR=/tmp
cd /opt/free-claude-code || exit 70
echo "FCC-LAUNCHER: cwd=$PWD"
echo "FCC-LAUNCHER: python=$(/opt/free-claude-code/.venv/bin/python --version 2>&1)"
exec /opt/free-claude-code/.venv/bin/python -X faulthandler -u /opt/free-claude-code/.venv/bin/fcc-server
LAUNCHER
    chmod 0755 /usr/local/bin/fcc-server-android
    rm -rf .git /root/.cache/uv
  '

echo "Smoke-testing FCC server"
sudo chroot "$ROOTFS" /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
  HOST=127.0.0.1 PORT=8082 LANG=C.UTF-8 /usr/local/bin/fcc-server-android \
  >"$WORK_DIR/fcc-smoke.log" 2>&1 &
FCC_PID=$!
ready=0
for _ in $(seq 1 30); do
  if curl -fsS --max-time 2 http://127.0.0.1:8082/admin >/dev/null; then ready=1; break; fi
  if ! kill -0 "$FCC_PID" 2>/dev/null; then break; fi
  sleep 1
done
kill "$FCC_PID" 2>/dev/null || true
wait "$FCC_PID" 2>/dev/null || true
if [ "$ready" -ne 1 ]; then
  cat "$WORK_DIR/fcc-smoke.log" >&2 || true
  echo "FCC Admin UI smoke test failed" >&2
  exit 1
fi
echo "FCC Admin UI smoke test passed"

# Remove build-only development packages and caches, keep runtime libraries.
sudo chroot "$ROOTFS" /usr/bin/env -i PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
  DEBIAN_FRONTEND=noninteractive bash -lc '
    apt-get purge -y build-essential pkg-config libssl-dev libffi-dev libsqlite3-dev zlib1g-dev || true
    # Keep auto-installed runtime libraries that Python wheels may link against.
    apt-get clean
    rm -rf /var/lib/apt/lists/* /var/cache/apt/archives/*
    # Keep Debian copyright files for the Ubuntu packages shipped in the image.
    find /usr/share/doc -mindepth 2 -type f ! -name copyright ! -name copyright.* -delete
    find /usr/share/doc -mindepth 2 -type d -empty -delete
    rm -rf /usr/share/man/*
  '

cleanup_mounts
trap - EXIT

echo "Fetching Termux PRoot Android ARM64 binaries"
PROOT_DIR="$WORK_DIR/proot"
rm -rf "$PROOT_DIR"
mkdir -p "$PROOT_DIR/usr/bin" "$PROOT_DIR/usr/lib" "$PROOT_DIR/usr/libexec/proot"
curl -fsSL --retry 4 --retry-all-errors -o "$WORK_DIR/Packages.gz" "$TERMUX_MIRROR/dists/stable/main/binary-aarch64/Packages.gz"
gzip -dc "$WORK_DIR/Packages.gz" > "$WORK_DIR/Packages"
fetch_deb() {
  local pkg="$1" filename deb
  filename="$(awk -v p="$pkg" '$0 == "Package: " p {found=1} found && $1 == "Filename:" {print $2; exit}' "$WORK_DIR/Packages")"
  [ -n "$filename" ] || { echo "Termux package missing: $pkg" >&2; exit 1; }
  deb="$WORK_DIR/$(basename "$filename")"
  curl -fsSL --retry 4 --retry-all-errors -o "$deb" "$TERMUX_MIRROR/$filename"
  printf '%s\n' "$deb"
}
for pkg in proot libtalloc libandroid-shmem libandroid-support; do
  deb="$(fetch_deb "$pkg")"
  rm -rf "$WORK_DIR/deb"; mkdir -p "$WORK_DIR/deb"
  (cd "$WORK_DIR/deb" && ar x "$deb")
  data="$(find "$WORK_DIR/deb" -name 'data.tar.*' -print -quit)"
  tar -xf "$data" -C "$WORK_DIR/deb"
  src="$WORK_DIR/deb/data/data/com.termux/files/usr"
  [ -d "$src" ] || { echo "Unexpected Termux package layout: $pkg" >&2; exit 1; }
  cp -a "$src/." "$PROOT_DIR/usr/"
done
bash "$SCRIPT_DIR/patch-proot-prefix.sh" "$PROOT_DIR/usr" "$APP_PACKAGE"
if grep -rqF -- "/data/data/com.termux/files/usr" "$PROOT_DIR/usr"; then
  echo "Unpatched Termux prefix remains" >&2; exit 1
fi

PAYLOAD="$WORK_DIR/payload"
rm -rf "$PAYLOAD"; mkdir -p "$PAYLOAD"
cp -a "$PROOT_DIR/usr" "$PAYLOAD/usr"
echo "Packing Ubuntu rootfs (this may take a few minutes)"
sudo tar -C "$ROOTFS" --numeric-owner --owner=0 --group=0 -cf - . | xz -9 -T0 --check=crc32 > "$OUT_DIR/rootfs.tar.xz"
tar -C "$PAYLOAD" --numeric-owner --owner=0 --group=0 -cf - . | xz -9 -T0 --check=crc32 > "$OUT_DIR/proot.tar.xz"
ROOTFS_SHA="$(sha256sum "$OUT_DIR/rootfs.tar.xz" | cut -d' ' -f1)"
PROOT_SHA="$(sha256sum "$OUT_DIR/proot.tar.xz" | cut -d' ' -f1)"
ROOTFS_BYTES="$(stat -c%s "$OUT_DIR/rootfs.tar.xz")"
PROOT_BYTES="$(stat -c%s "$OUT_DIR/proot.tar.xz")"
python3 - "$OUT_DIR/runtime-manifest.json" <<PY
import json, sys
data = {
  "schema": 1,
  "arch": "arm64-v8a",
  "appPackage": "$APP_PACKAGE",
  "fccCommit": "$FCC_COMMIT",
  "python": "3.14.10",
  "ubuntu": "$UBUNTU_VERSION",
  "rootfs": {"file":"rootfs.tar.xz","bytes":int("$ROOTFS_BYTES"),"sha256":"$ROOTFS_SHA"},
  "proot": {"file":"proot.tar.xz","bytes":int("$PROOT_BYTES"),"sha256":"$PROOT_SHA"}
}
with open(sys.argv[1], "w", encoding="utf-8") as f:
    json.dump(data, f, indent=2)
    f.write("\n")
PY
echo "Payload ready:"
ls -lh "$OUT_DIR"
