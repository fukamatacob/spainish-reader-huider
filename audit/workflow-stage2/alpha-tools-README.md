# Alpha toolchain — reusable environment and verification helpers

Created 03.12.2026 after the Library iteration was returned for a defect that
was already in the TL's earlier review but never reached the executor, plus four
recurring packaging defects and one broken emulator rebuilt from scratch.

Purpose: stop re-deriving the same environment and re-writing the same checks
every iteration. Nothing here is project state; nothing here installs software,
downloads, pushes or merges.

## Tools

| File | What it does | When to use |
|---|---|---|
| `env.sh` | Resolves the real SDK / AVD / JDK paths, exports `PATH`, and proves the system image is complete before anything tries to boot | `source` at the start of any verification work |
| `emu.sh` | `status` / `start` / `wait` / `check` / `stop` for the verification emulator | before and after device evidence; `check` confirms the fixed baseline (API 36, 1440×3120, 515 dpi) |
| `verify-handoff.sh` | **Preliminary** completeness checker (see limits below) | when a requested package needs a consistency check |
| `validate-tests.py` | Single test-evidence validation path used by verify-handoff | called by verify-handoff only |
| `check-task.sh` | Compares a written checklist of TL requirements against what was actually delivered | when checking a written TL checklist is useful |

## What `verify-handoff.sh` checks

Completeness and self-consistency only:

- ZIP integrity, single package root
- `SHA256SUMS` present, every entry verifies, **every file covered, no phantom entries**
- required files explicitly required via `--expect`
- APK present; hash sidecars agree with the actual file; signer printed
- test records parsed from the original XML, duplicates collapsed, totals compared
  against `--tests jvm=…,android=…`
- worktree clean; HEAD/parent match the claim; bundle verifies and contains HEAD;
  diff reverse-applies
- screenshots present, no suspiciously small files

It deliberately does **not** judge correctness, style, UX or architecture. Passing
it means the package is internally honest, not that the work is accepted.

**Status per the TL decision (03.12):** `verify-handoff.sh` is a *preliminary*
check, not an unconditional gate of evidence truth. `validate-tests.py` is usable
with the constraints below.

Test-evidence rules enforced by `validate-tests.py` (one path, one verdict):
missing XML while `--tests` declares totals fails; unparsable XML fails; an
invalid JUnit root fails; a failed case in an *unclassified* file fails rather
than being skipped; a failure nested inside a child `<testsuite>` is counted from
the `<testcase>`, not from the parent's aggregate attributes.

## What `check-task.sh` enforces

Every TL requirement gets a line with a `proof:` pointer. An item that is ticked
but has no proof is reported `UNPROVEN`, because that is precisely how the
`refreshLibrary` requirement was lost: it was stated, never relayed, never
checked. `--strict` exits non-zero while anything is open or unproven.

## Fixed paths (verified 03.12.2026)

| Item | Path |
|---|---|
| Project root | `ReaderHuider/` |
| Worktree | `ReaderHuider/worktrees/alpha` |
| Build SDK | `ReaderHuider/artifacts/ALPHA-SDK/sdk` |
| Runtime SDK (the one the AVD boots from) | `$TMPDIR/opencode/android-sdk` |
| JDK 21 | `ReaderHuider/main/.cache/tools/jdk21/Contents/Home` |
| AVD home | `ReaderHuider/main/.cache/avd` |
| AVD name | `reader-poc01-s25` |

The runtime SDK is under the system temp directory and can be wiped by the OS.
`emu.sh start` fails fast with a specific reason if the system image is missing
`kernel-ranchu`, which is what broke the Library run.

## Usage

```bash
source relay/alpha-tools/env.sh && rh_check_env

relay/alpha-tools/emu.sh start
relay/alpha-tools/emu.sh check

relay/alpha-tools/verify-handoff.sh \
  --zip artifacts/ALPHA-XXX.zip \
  --base <parent-sha> \
  --tests jvm=232,android=89 \
  --expect handoff/HANDOFF.txt \
  --expect handoff/change.diff

relay/alpha-tools/check-task.sh --checklist relay/alpha-tools/checklists/ALPHA-XXX.md --strict
```

## Checklists

For an existing checklist, use the tool's input format above. The Issue and
the TL's assignment remain the source of requirements. A separate checklist,
archive, APK or checksum manifest is only useful when it answers a concrete
verification need. For textual evidence, send the requested readable files
or GitHub links directly.
