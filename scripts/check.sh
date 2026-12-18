#!/bin/sh
# Runs every check. Used by the pre-push hook; run it by hand any time.
cd "$(dirname "$0")/.." || exit 1

command -v gitleaks >/dev/null || { echo "gitleaks is not installed" >&2; exit 1; }
for bin in bench/.venv/Scripts bench/.venv/bin; do
    [ -d "$bin" ] && venv="$PWD/$bin"
done
[ -n "$venv" ] || { echo "bench/.venv is missing; see bench/README.md" >&2; exit 1; }

logs=$(mktemp -d)
trap 'rm -rf "$logs"' EXIT

secrets() { gitleaks git --config .gitleaks.toml --redact --no-banner .; }
python() {
    "$venv/ruff" check . && "$venv/ruff" format --check . &&
        "$venv/pytest" -q bench/tests tests/home_assistant/test_store.py
}
android() { cd android && ./gradlew check --console=plain; }

for check in secrets python android; do
    ( "$check" >"$logs/$check" 2>&1; echo $? >"$logs/$check.exit" ) &
done
wait

failed=0
for check in secrets python android; do
    if [ "$(cat "$logs/$check.exit")" = 0 ]; then
        echo "ok    $check"
    else
        failed=1
        echo "FAIL  $check"
        cat "$logs/$check"
    fi
done
exit $failed
