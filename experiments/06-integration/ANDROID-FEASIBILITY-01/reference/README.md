# Local reference generation

`build_parity_reference.py` is a local-only script. It reads the accepted
worktrees, runs the accepted compact SimAlign INT8/FP32 code on the 4 synthetic
and 13 development cases, verifies INT8 against the accepted predictions, and
writes `parity-reference.json`. That file and its vectors are ignored because
they contain corpus text and model outputs.

The APK uses the derived, local-only assets `cases/parity.json` and
`cases/warm30.json`. Their SHA-256 values are recorded in the handoff and in the
export `run.json`.

No inference is run by the APK build.
