#!/data/data/com.termux/files/usr/bin/bash
set -e

REPO_URL="https://github.com/Scripting-404/Music.git"
BRANCH="main"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

echo "=== PulseEye Music - Termux Auto Upload ke GitHub ==="

# Pastikan git & gh terpasang
if ! command -v git >/dev/null 2>&1; then
  echo "[!] Memasang git..."
  pkg install -y git
fi

if command -v gh >/dev/null 2>&1; then
  echo "[*] Mengecek login GitHub CLI..."
  if gh auth status >/dev/null 2>&1; then
    echo "[OK] GitHub CLI sudah login."
    gh auth setup-git || true
  else
    echo "[!] gh belum login. Lanjutkan dengan credential git yang sudah tersimpan..."
  fi
fi

cd "$SCRIPT_DIR"

if [ ! -d ".git" ]; then
  git init -b "$BRANCH"
else
  git checkout -B "$BRANCH"
fi

# Set identitas git jika belum ada
if [ -z "$(git config user.name)" ]; then
  git config user.name "Scripting-404"
fi
if [ -z "$(git config user.email)" ]; then
  git config user.email "scripting404@users.noreply.github.com"
fi

git remote remove origin 2>/dev/null || true
git remote add origin "$REPO_URL"

git add -A
if git diff --cached --quiet; then
  echo "[!] Tidak ada perubahan baru untuk di-commit."
else
  git commit -m "feat: PulseEye Music Android APK with Rust DSP, floating eye, frequency bar, virtualizer & auto-release CI"
fi

echo "[*] Mengunggah ke $REPO_URL (branch: $BRANCH)..."
git push -u origin "$BRANCH" --force

echo ""
echo "=== BERHASIL DIUNGGAH! ==="
echo "Build otomatis sedang berjalan di GitHub Actions:"
echo "  https://github.com/Scripting-404/Music/actions"
echo "Setelah selesai (~4-6 menit), APK rilis otomatis tersedia di:"
echo "  https://github.com/Scripting-404/Music/releases"
