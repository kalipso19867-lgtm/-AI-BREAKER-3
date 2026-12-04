#!/usr/bin/env bash
set -euo pipefail
PREFIX_DIR="${1:?usage: patch-proot-prefix.sh <extracted-proot-usr-dir> [package]}"
PACKAGE="${2:-com.fccapp}"
OLD="/data/data/com.termux/files/usr"
NEW="/data/data/$PACKAGE/files/usr"
[ "${#OLD}" -eq "${#NEW}" ] || { echo "prefix length mismatch" >&2; exit 1; }
patched=0
while IFS= read -r -d '' file; do
  if grep -qF -- "$OLD" "$file" 2>/dev/null; then
    OLD="$OLD" NEW="$NEW" perl -0777 -pi -e '
      my $old = $ENV{OLD}; my $new = $ENV{NEW};
      s/\Q$old\E/$new/g;
    ' "$file"
    patched=$((patched + 1))
  fi
done < <(find "$PREFIX_DIR" -type f -print0)
[ "$patched" -gt 0 ] || { echo "No Termux prefix found in PRoot payload" >&2; exit 1; }
if grep -rqF -- "/data/data/com.termux/files/usr" "$PREFIX_DIR"; then
  echo "Termux prefix remains after patch" >&2; exit 1
fi
echo "Patched $patched PRoot files for $PACKAGE"
