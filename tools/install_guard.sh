#!/bin/sh
# Install the local fail-closed pre-push guard and its trusted policy copy.
set -eu

root=$(git rev-parse --show-toplevel)
cd "$root"

if [ ! -f tools/guard_policy.json ]; then
    echo "install_guard: tools/guard_policy.json is missing" >&2
    exit 1
fi

guard_dir="$root/.git/reader-huider-guard"
mkdir -p "$guard_dir"
cp tools/guard_policy.json "$guard_dir/policy.json"

if command -v shasum >/dev/null 2>&1; then
    hash=$(shasum -a 256 "$guard_dir/policy.json" | awk '{print $1}')
elif command -v sha256sum >/dev/null 2>&1; then
    hash=$(sha256sum "$guard_dir/policy.json" | awk '{print $1}')
else
    echo "install_guard: no SHA-256 tool found" >&2
    exit 1
fi
printf '%s  policy.json\n' "$hash" > "$guard_dir/policy.json.sha256"

chmod +x tools/guard.py tools/install_guard.sh .githooks/pre-push
git config core.hooksPath .githooks

echo "install_guard: policy installed at .git/reader-huider-guard/policy.json"
echo "install_guard: core.hooksPath=.githooks"
echo "install_guard: note: --no-verify bypasses the local hook by design"
