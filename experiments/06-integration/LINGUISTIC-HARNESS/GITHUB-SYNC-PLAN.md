# GitHub synchronization plan — private development remote

**Status:** private bootstrap checkpoint pushed once. Guard v2 is under
independent review; **no further push is authorized**.

The canonical development clone is `worktrees/private-dev`, created from the
approved remote root `6575ece`; it has no old project history.

## 1. Actual state

| Item | Value |
|---|---|
| Public repository | `https://github.com/fukamatacob/spainish-reader-huider` — unchanged |
| Private development repository | `https://github.com/fukamatacob/spainish-reader-huider-dev` |
| Private visibility | `private=true`, verified via GitHub API |
| Private repository contents | one branch, one commit, 176 files |
| Default branch | `review/bootstrap-43a24c0` (set by GitHub on first push; `main` does not exist) |
| First private checkpoint | `6575ece21a541efad3d35e6561246473910a3d43` / tree `bbe60a1437914d9375d5a07c1d73f97e28fbe917` |
| Last reviewed code checkpoint | `2448da9482eb4806258e1375c0d98c0eee046120` (R3.1 source review ACCEPTED) |
| R1 source checkpoint | documentation/infra commits after `2448da9`; exact SHA is recorded in `SNAPSHOT-MANIFEST.json` to avoid a self-referential commit |
| Frozen APK 0.3.1 build checkpoint | `62ffc75` |
| Frozen APK SHA-256 | `d92f01b251c9761395b0a5faf24343095fe73e4876587cfb1e972b72a2f9871e` |
| First source push | performed once and independently verified |
| Old Git history | **not imported** |
| Guard v2 | implemented locally, awaiting independent review; no push |

R3.1 source review is accepted. Snapshot R1 was accepted and pushed as the
single private root. Its guard v1 had P1/P2 defects; Guard v2 replaces it
locally and remains **BLOCKED pending review**.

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

## 4. Pre-push guard v2

`.gitignore` is necessary but insufficient: `git add -f` can bypass it. Guard v2
uses an exact path/type policy and checks the Git objects that become newly
reachable, not only the final tree.

Components:

- `tools/guard_policy.json` — exact file allowlist plus allowed refs, tag
  prefixes and remote URL; new paths require a reviewed policy update;
- `tools/guard.py` — `--push` checks all newly reachable commits from every
  pushed ref; `--rev` checks all reachable history for CI;
- `.githooks/pre-push` — reads the installed trusted policy copy;
- `tools/install_guard.sh` — installs the hook and copies the policy into
  `.git/reader-huider-guard/` with a SHA-256 sidecar;
- `.github/workflows/private-guard.yml` — independent Actions check for push and
  pull requests.

Install locally:

```bash
sh tools/install_guard.sh
```

The hook fails closed if the installed policy is missing or its hash changes.
It rejects unknown paths, unknown types, forbidden extensions/names, dictionary
and corpus data, APKs, results, screenshots, logs, secrets and non-commit tags.
It checks every commit added by branch creation/update and every commit
reachable from a new tag.

Limits:

- `git push --no-verify` bypasses the local hook. The hook is not a security
  boundary.
- GitHub Actions without branch protection reports but does not block a push.
- The workflow and policy live in the pushed tree; a compromised branch can
  change them. Independent review remains required.

### GitHub Free server-side limits

For a private repository owned by a personal GitHub Free account, branch
protection rules/rulesets and required status checks are not available/enforced;
GitHub documents protected branches for public Free repositories and for
private repositories on Pro/Team/Enterprise. Therefore:

- a failing Actions workflow is advisory without branch protection;
- required reviewers, code owners and required checks cannot be relied on on
  Free private repositories;
- `review/bootstrap-*` and later `main` are not server-protected today;
- Guard v2, independent review and the repository's deployment procedure are
  the current controls, with server protection deferred until an approved plan
  change or organization setup.

No GitHub Pro purchase is initiated by this task.

## 5. Review and push gate

1. Freeze the canonical clone source checkpoint SHA.
2. Run Guard v2 over the full history and run `tools/test_guard.py`.
3. Produce a delta and manifest for independent review.
4. Obtain independent **ACCEPTED** for Guard v2.
5. Only then push a checkpoint to a reviewed private `review/*` or `task/*`
   branch.
6. Verify remote visibility, SHA, tree, ref list and absence of forbidden
   objects.
7. Do not assume `main` exists or is protected; it must be created and
   protected in a separate step after Guard v2.

No direct push to private `main` is allowed. The public repository is not
synchronized automatically.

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
- `sh tools/install_guard.sh` has installed the current policy.
- `.githooks/pre-push` checks every pushed ref and newly reachable commit.
- `tools/test_guard.py` passes.
- No APK/AAB/DB/EPUB/user text/corpus/screenshot/log/secret path is present.
- Remote visibility is still PRIVATE.
- The pushed SHA, tree and new objects match the reviewed delta.

## 8. Current next action

Review Guard v2 policy, tests and canonical-history proof. **Do not push** until
the independent Guard review returns ACCEPTED.
