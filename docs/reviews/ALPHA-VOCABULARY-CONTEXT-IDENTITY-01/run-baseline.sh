#!/bin/sh
# ALPHA-VOCABULARY-CONTEXT-IDENTITY-01 — prove the new contract fails on the base.
#
# The base c78cf51 has the old event-count projection. The new tests and the new
# product code both live in this branch, so a plain checkout of the base cannot run
# them. Instead this script reverts ONLY the projection in a scratch worktree and
# keeps the new tests, which is exactly the question TL asked: does the normative
# regression detect the old behaviour?
#
# Everything is one log, bound to the hash read back from the device.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-vocabulary-context-identity-01"
OUT="$ROOT/artifacts/ALPHA-VOCABULARY-CONTEXT-IDENTITY-01/evidence/baseline"
TMPWT="$ROOT/worktrees/tmp-vocab-baseline"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"

export JAVA_HOME="$ROOT/main/.cache/tools/jdk21/Contents/Home"
export ANDROID_HOME="$ROOT/artifacts/ALPHA-SDK/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/main/.cache/gradle-handoff-alpha"

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }
installed_sha() {
  p=$(T shell pm path "$PKG" | tr -d '\r' | sed 's/package://')
  T exec-out "sha256sum $p" | awk '{print $1}'
}
cleanup() { git -C "$WT" worktree remove --force "$TMPWT" >/dev/null 2>&1 || true; }
trap cleanup EXIT

echo "== committed tree =="
git -C "$WT" rev-parse HEAD
git -C "$WT" rev-parse 'HEAD^{tree}'

echo "== scratch worktree with ONLY the projection reverted =="
cleanup
git -C "$WT" worktree add --detach "$TMPWT" HEAD >/dev/null
REPO="$TMPWT/experiments/06-integration/INT0"
python3 - "$REPO/core/src/main/kotlin/net/awkay/spanishreader/integration/core/userdb/UserRepository.kt" <<'PY'
import pathlib, sys
p = pathlib.Path(sys.argv[1])
s = p.read_text()
start = s.index("    fun vocabularyDetail(lexicalUnitId: String): VocabularyDetail? {")
end = s.index("    private fun readVocabularyContexts(lexicalUnitId: String): ContextRead {")
# Restore the base-style event listing: every event is a context, no grouping.
old = '''    fun vocabularyDetail(lexicalUnitId: String): VocabularyDetail? {
        val entries = vocabularyEntries()
        val entry = entries.firstOrNull { it.lexicalUnitId == lexicalUnitId } ?: return null
        val contexts = mutableListOf<VocabularyContext>()
        db.rawQuery(
            """SELECT e.id, e.surface_form, e.context_sentence, e.document_id, d.title, e.occurred_at
               FROM lookup_events e
               JOIN documents d ON d.id = e.document_id
               WHERE e.display_committed = 1
                 AND e.resolution = 'RESOLVED'
                 AND e.lexical_unit_id = ?
               ORDER BY e.occurred_at DESC, e.id
               LIMIT ?""",
            arrayOf(lexicalUnitId, VOCABULARY_CONTEXT_LIMIT.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                contexts += VocabularyContext(
                    eventId = cursor.getString(0),
                    surfaceForm = cursor.getString(1),
                    sentence = cursor.getString(2),
                    documentId = cursor.getString(3),
                    documentTitle = cursor.getString(4),
                    occurredAt = cursor.getLong(5),
                )
            }
        }
        val total = db.rawQuery(
            """SELECT COUNT(*) FROM lookup_events
               WHERE display_committed = 1 AND resolution = 'RESOLVED' AND lexical_unit_id = ?""",
            arrayOf(lexicalUnitId),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
        return VocabularyDetail(
            entry = entry,
            contexts = contexts,
            totalContextCount = total,
            distinctContexts = contexts.map {
                VocabularyContextGroup(null, it, 1)
            },
            unavailableContextCount = 0,
        )
    }

'''
s = s[:start] + old + s[end:]
p.write_text(s)
print("projection reverted to event counting")
PY
echo "PROJECTION_REVERTED=$(grep -c 'distinctContexts = contexts.map' "$REPO/core/src/main/kotlin/net/awkay/spanishreader/integration/core/userdb/UserRepository.kt")"

# Assets are gitignored and absent from a fresh worktree.
ASSETS="$REPO/core/src/main/assets"
SRC="$WT/experiments/06-integration/INT0/core/src/main/assets"
cp "$SRC/int0-dictionary-v1.db" "$ASSETS/"
cp "$SRC/int1-english-expressions.tsv" "$ASSETS/"
cp "$SRC/int1-english-forms.tsv" "$ASSETS/"
cp "$SRC/int1-english-pack.tsv" "$ASSETS/"

echo "== build reverted projection with the new tests =="
cd "$REPO"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest >/dev/null
BUILD_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')
echo "BASELINE_BUILD_APK_SHA=$BUILD_SHA"

echo "== install =="
T install -r app/build/outputs/apk/debug/app-debug.apk | tee /dev/stderr | grep -q Success || {
  echo "INSTALL FAILED"; exit 1; }
T install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tee /dev/stderr | grep -q Success || {
  echo "TEST APK INSTALL FAILED"; exit 1; }
INSTALLED=$(installed_sha)
echo "BASELINE_INSTALLED_APK_SHA=$INSTALLED"
if [ "$BUILD_SHA" = "$INSTALLED" ]; then
  echo "BINDING=installed-apk-equals-build"
else
  echo "BINDING=MISMATCH"; exit 1
fi

echo "== run the normative suites against the old projection =="
for cls in VocabularyRepositoryTest VocabularyNavigationTest VocabularyDuplicateContextProbeTest; do
  T shell pm clear "$PKG" >/dev/null 2>&1 || true
  T logcat -c 2>/dev/null || true
  T shell am instrument -w -r -e class "$PKG.$cls" "$RUNNER" > "$OUT/$cls-baseline.txt" 2>&1 || true
  verdict=$(grep -E "^OK \(|FAILURES" "$OUT/$cls-baseline.txt" | tail -1 || true)
  counts=$(grep -E "Tests run" "$OUT/$cls-baseline.txt" | tail -1 || true)
  echo "BASELINE_RESULT|$cls|${verdict:-no-verdict}|${counts:-no-counts}"
done
echo "--- the assertions that fire ---"
grep -hE "AssertionError" "$OUT"/*-baseline.txt | head -12 || true

echo "== restore the fixed build on the device =="
cd "$WT/experiments/06-integration/INT0"
./gradlew --offline :app:assembleDebug >/dev/null
T install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
echo "RESTORED_APK_SHA=$(installed_sha)"
echo "DONE"
