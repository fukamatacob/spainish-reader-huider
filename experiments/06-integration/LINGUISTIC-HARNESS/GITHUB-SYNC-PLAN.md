# GitHub synchronization plan — private development remote

**Status:** active bootstrap plan. A private repository exists, but **no source
has been pushed**. The first snapshot is still awaiting independent review.

## 1. Actual state

| Item | Value |
|---|---|
| Public repository | `https://github.com/fukamatacob/spainish-reader-huider` — unchanged |
| Private development repository | `https://github.com/fukamatacob/spainish-reader-huider-dev` |
| Private visibility | `private=true`, verified via GitHub API |
| Private repository contents | empty; 0 branches, 0 KB |
| Default branch setting | `main`, but not yet created/protected |
| Last reviewed code checkpoint | `2448da9482eb4806258e1375c0d98c0eee046120` (R3.1 source review ACCEPTED) |
| R1 source checkpoint | documentation/infra commits after `2448da9`; exact SHA is recorded in `SNAPSHOT-MANIFEST.json` to avoid a self-referential commit |
| Frozen APK 0.3.1 build checkpoint | `62ffc75` |
| Frozen APK SHA-256 | `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e` |
| First source push | **not performed** |
| Old Git history | **not imported** |

R3.1 source review is accepted. The initial cleanup snapshot was
`daf85907d98343a21ba2fc5a77a72e079c704cde`; it received **CHANGES REQUESTED**
for safe-sync issues. Snapshot R1 replaces it and remains **BLOCKED pending
review**.

## 2. Owner authorization

The owner authorized, only within this scope:

- creating the private GitHub repository;
- synchronizing reviewed source, tests and approved documentation;
- checkpoint pushes to private review/task branches after the snapshot content
  is checked and independently accepted.

The owner did **not** authorize:

- publishing the private repository or changing the public repository;
- transferring APKs/AABs, English Pack, expressions, form index, real dictionary
  databases, EPUB/user texts, old corpus/holdout data, screenshots or logs;
- transferring `.env`, `local.properties`, keystores, keys, tokens or secrets;
- importing the old Git history;
- force-pushes, destructive resets or automatic conflict resolution.

## 3. Data and history ban

The following must never enter the private repository:

- APK/AAB and build outputs;
- `int1-english-pack.tsv`, `int1-english-expressions.tsv`,
  `int1-english-forms.tsv`, `int0-dictionary-v1.db` and any real dictionary DB;
- EPUB files and owner/user text fixtures;
- INT1 corpus/holdout TSV files and LINGUISTIC-HARNESS samples derived from
  them;
- screenshots, images, test-result XML, diagnostic logs and live-request data;
- `.env`, `local.properties`, keystore/private keys and credentials;
- `.git` from the old project or its history.

Explicit allowlist, not “everything not ignored”, is the only accepted model.

## 4. Pre-push guard

`.gitignore` is necessary but insufficient: `git add -f` can bypass it. The
repository therefore contains:

- root `.gitignore` for local assets, APKs, corpora, user text, results and
  configuration secrets;
- `tools/verify_private_snapshot.py` — explicit allowlist/denylist verifier over
  the complete Git tree;
- `.githooks/pre-push` — mandatory hook that checks every pushed tree-ish and
  fails on an unknown path, forbidden extension or denylisted directory.

Enable it in any clone that may push:

```bash
git config core.hooksPath .githooks
```

The hook is not bypassed by `.gitignore` and must not be skipped with
`--no-verify`.

## 5. Review and push gate

1. Freeze the source checkpoint SHA.
2. Build the cleaned snapshot in a new repository with one bootstrap commit.
3. Produce `SNAPSHOT-MANIFEST.json`, a Git bundle and a delta report.
4. Obtain independent **ACCEPTED** for the new snapshot.
5. Push only the accepted snapshot to:

```text
review/bootstrap-<source-sha-short>
```

6. Verify remote visibility, SHA, tree and absence of forbidden files.
7. Check which branch GitHub actually made default in the initially empty
   repository. Do not assume `main` exists or is protected.
8. Merge to private `main` only after a separate accepted code review.

No direct push to private `main` is allowed before review. The public
repository is not synchronized automatically.

## 6. Checkpoint workflow after bootstrap

- One writer per branch/worktree.
- Each checkpoint records the exact source SHA, tests, artifact/resource hashes
  outside Git and review status.
- Private `main` receives only reviewed checkpoints.
- `PROJECT_STATE.md` and current docs are synchronized with the reviewed
  checkpoint.
- Physical D-test builds and review bundles remain local/secure artifacts;
  GitHub is not the APK/Pack distribution channel.
- No force push, merge, rebase or reset is part of this workflow.

## 7. Verification before every push

- `git status --ignored` shows only expected local caches.
- `.githooks/pre-push` runs successfully over the exact pushed tree.
- No APK/AAB/DB/EPUB/user text/corpus/screenshot/log/secret path is present.
- Snapshot manifest files and SHA-256 values match the pushed tree.
- Remote visibility is still PRIVATE.
- The pushed SHA and tree match the reviewed bundle.

## 8. Current next action

Prepare and review snapshot R1 delta. **Do not push** until the independent
snapshot review returns ACCEPTED.
