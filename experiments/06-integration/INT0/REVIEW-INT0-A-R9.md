# REVIEW-INT0-A-R9

**Verdict — PASS.** Reviewed all five Checkpoint A documents at clean detached HEAD `b701998a32033100f7c7ff0f6b22692ac5317dc4` against base `00d11dc6e50e2b94fc7f050b478f6065ec1f32ab`. The diff contains only those documents. No R1–R8 finding remains open.

**Findings by severity**

- **BLOCKER / HIGH / MEDIUM** — None.
- **LOW, editorial** — The R8 recap attributes the 3,500-unit regression to R8 and describes both boundaries as snapping inward. R7 found the long-token regression. The operative rule snaps the start backward and the end inward before trimming excess context. [CHECKPOINT-A.md:193](CHECKPOINT-A.md)

**R8 closed.** The independent UTF-16 probe returned `[1,4001)` for `2500×a + vino + 1497×b` and `[1,4000)` for `4000×a + 😀 + z`. It preserved the full 3,500-unit token in `[500,4500)` and the full 4,000-unit token in `[1000,5000)`, rejected the 4,001-unit token, and confirmed left-first trimming on a tie. Across 20,000 additional generated cases, no accepted window truncated a token or split a code point. [USER-DB-CONTRACT.md:198](USER-DB-CONTRACT.md)

The verbatim DDL passed an in-memory SQLite 3.51.0 probe with foreign keys enabled. It produced 24 expected write rejections and verified finalization, promotion, `PINNED` retention, and migration rollback. `foreign_key_check` returned no rows and `integrity_check` returned `ok`.

**Residual verification** — B still needs Kotlin clipping tests, Android API 26 SQLite and seeded migration evidence, Compose visibility and rotation, and force-stop recovery. C needs mock HTTP verification. D needs APK asset inspection and a separate S25 Plus result.
