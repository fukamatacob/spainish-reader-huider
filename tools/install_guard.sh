#!/bin/sh
# Install the local fail-closed pre-push guard and its trusted policy/guard copy.
set -eu

root=$(git rev-parse --show-toplevel)
cd "$root"

if [ ! -f tools/guard_policy.json ] || [ ! -f tools/guard.py ]; then
    echo "install_guard: guard policy or executable is missing" >&2
    exit 1
fi

guard_dir=$(git rev-parse --git-path reader-huider-guard)
case "$guard_dir" in
    /*) ;;
    *) guard_dir="$root/$guard_dir" ;;
esac
mkdir -p "$guard_dir"

cp tools/guard.py "$guard_dir/guard.py"
cp tools/guard_policy.json "$guard_dir/policy.json"

if command -v shasum >/dev/null 2>&1; then
    policy_hash=$(shasum -a 256 "$guard_dir/policy.json" | awk '{print $1}')
    guard_hash=$(shasum -a 256 "$guard_dir/guard.py" | awk '{print $1}')
elif command -v sha256sum >/dev/null 2>&1; then
    policy_hash=$(sha256sum "$guard_dir/policy.json" | awk '{print $1}')
    guard_hash=$(sha256sum "$guard_dir/guard.py" | awk '{print $1}')
else
    echo "install_guard: no SHA-256 tool found" >&2
    exit 1
fi

python3 - "$guard_dir/policy.json" "$guard_hash" <<'PY'
import json
import sys
policy_path, actual = sys.argv[1], sys.argv[2]
policy = json.load(open(policy_path, encoding="utf-8"))
expected = policy.get("guard_sha256")
if expected != actual:
    raise SystemExit("install_guard: guard executable hash does not match policy")
PY

printf '%s  policy.json\n' "$policy_hash" > "$guard_dir/policy.json.sha256"
printf '%s  guard.py\n' "$guard_hash" > "$guard_dir/guard.py.sha256"

chmod +x tools/guard.py tools/install_guard.sh .githooks/pre-push
git config core.hooksPath .githooks

echo "install_guard: installed policy and executable at $guard_dir"
echo "install_guard: core.hooksPath=.githooks"
echo "install_guard: note: --no-verify bypasses the local hook by design"
