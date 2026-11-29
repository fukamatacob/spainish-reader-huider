# GitHub workflow — public repository

**Status:** canonical public workflow. This document supersedes the old private
snapshot/Guard plan.

## 1. Canonical repository

| Item | Value |
|---|---|
| Public repository | `https://github.com/fukamatacob/spainish-reader-huider` |
| Public `main` at migration | `7bc85d2a94e4fff2b53b1439523ade6391170071` |
| Public main tree | `f5289d9f7cf54cf7f50e1c79baf5e1d43a1675b9` |
| Private repository | `fukamatacob/spainish-reader-huider-dev` — retained as historical, not the primary remote |
| Migration working branch | `work/public-repo-sync-01` |
| Migration base | `4772bb5204bc44c4683f6ee1ad5e17e1ee5cca58` / tree `62b30d20837655baeefffcc29c885bdd1e131462` |

The public `main` is older, unrelated history. It was not force-pushed or
rewritten. The migration branch is published separately. Merging the unrelated
histories, changing the default branch or replacing `main` requires an explicit
owner decision.

## 2. Standard workflow

- One writer per branch/worktree.
- After each iteration: make a logical commit and push it to the working branch
  in the public repository.
- Push does not mean ACCEPTED, review approval or merge.
- The owner approves merge to `main`, default-branch changes and GitHub settings.
- Do not force-push, destructive-reset or automatically resolve conflicts.
- Do not merge unrelated histories automatically.
- Update documentation in the same iteration as the code or process change.
- No new infrastructure task without product justification.

Example:

```bash
git status --short --branch
git fetch https://github.com/fukamatacob/spainish-reader-huider.git
git push https://github.com/fukamatacob/spainish-reader-huider.git \
  HEAD:refs/heads/work/<task>-<slug>
```

## 3. What may be published

Allowed:

- source code, tests, build scripts and documentation;
- small original test fixtures with clear provenance and licence;
- reviewed manifests/checksums that do not expose protected data.

Not allowed:

- APK/AAB and build outputs;
- `int1-english-pack.tsv`, `int1-english-expressions.tsv`,
  `int1-english-forms.tsv`, `int0-dictionary-v1.db` and other dictionary DBs;
- EPUB files and owner/user text fixtures;
- INT1 corpus/holdout TSV files, LINGUISTIC-HARNESS samples and any gold data;
- blind holdout inputs or labels;
- screenshots, images, test-result XML, diagnostic logs and live-request data;
- `.env`, `local.properties`, keystore/private keys, tokens and credentials;
- the old project `.git` history.

The English Pack is an internal resource with unresolved licences/provenance.
Its presence in a local build does not authorize publishing it. The project
source code itself is not blocked merely because the external pack cannot be
published.

Blind holdout and gold are outside OpenCode access. Do not search for, read or
publish them.

## 4. History and release gates

- The published history is the verified current source history, not the old
  unrelated public `main` history and not the old PoC branches.
- Every published commit must be scanned for secrets, credentials, personal
  data, APK/dictionary assets, holdout/gold and licence-unconfirmed data.
- A public push of source is allowed after that scan. APK distribution remains a
  separate owner decision.
- The private repository is retained as an historical archive; no new
  checkpoint-sync or private-guard mechanism is developed.
- The obsolete private guard/snapshot files are removed from the current tip;
  historical commits retain them for audit only.

## 5. Historical private phase

The earlier private bootstrap (`review/bootstrap-43a24c0`,
`review/guard-v2.1-f285f10`, `review/ux-031-r1-f73220a`) and Guard v2.1 are
historical. They are not the current workflow and must not be reinstalled or
extended. Their exact commits remain available for audit in Git history.

## 6. Current next action

Complete PUBLIC-REPO-SYNC-01 and obtain independent review of the published
branch, its history audit and the unchanged public `main`. Do not change the
default branch, merge histories or publish APK/pack/holdout data without a
separate owner decision.
