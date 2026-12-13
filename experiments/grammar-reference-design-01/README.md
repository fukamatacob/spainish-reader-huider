# GRAMMAR-REFERENCE-DESIGN-01

Research anchor `16a45dd044c0ae4147e2762d8cd07a95cfd88307`.
[Task](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7677999866) · [Results and limits](REPORT.md)

| File | Role |
|---|---|
| `catalog.json` | Topic candidates, typed edges, source-section coverage and gaps |
| `source-map.json` | First-tranche claim ledger, specific references, status and limits |
| `pilot-reference.json` | 12 original reference entries, each with a discriminating contrast |
| `pilot-context.json` | 17 original sentence-level cases with spans and claim links |
| `review-notes.json` | Item-level author checks and correction notes |
| `batches.json`, [AUTHORING](AUTHORING.md) | Four exact batch specifications, worker prompt and reviewer gate |

Run from this directory with Python 3.9+ (standard library only).

```sh
PYTHONDONTWRITEBYTECODE=1 python3 validate.py
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest -v
```

The latter checks a B01 submission through the real CLI and verifies rejection
of deliberately invalid mutations. Original pilot inputs remain in the two
previous local worktrees; the delivered proposal and checks are self-contained.
