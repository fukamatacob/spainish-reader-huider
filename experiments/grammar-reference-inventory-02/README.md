# GRAMMAR-REFERENCE-INVENTORY-02 / SEMANTIC-FINAL-01

Research revision for [#142](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7682822824) from `45fe5f7da2089698640c3d9981f91a888b46733f`.

- [Current results and limitations](REPORT.md) and [production plan](PRODUCTION.md)
- [Catalog](catalog.json), [legacy crosswalk](legacy-crosswalk.json), [counts](counts.json) and [queue](queue.json)
- [Decisions with reasons and official locators](decision-evidence.json), [boundary contrasts](boundaries.tsv), [variant amendments](variant-edits.tsv), [priority decisions](priorities.tsv)
- [Academic evidence compiled in the prior phase](academic.tsv) and [chapter coverage](academic-coverage.tsv)
- [Run output](verification.txt) and [source hashes and extractor provenance](snapshot-provenance.json)

## Reproduce from existing snapshots

Run from the root of this checkout. `PRIOR` is the pinned feasibility experiment directory. No network use is needed for either pass.

```sh
WORK=experiments/grammar-reference-inventory-02
RUN=$(mktemp -d)
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s "$WORK" -v
python3 "$WORK/semantic.py" --prior "$PRIOR" --out "$RUN/local" --public "$RUN/public"
for file in catalog.json counts.json legacy-crosswalk.json queue.json decision-evidence.json; do
  diff -u "$WORK/$file" "$RUN/public/$file" || exit 1
done
```

The previous extractor is carried byte-for-byte as original research code to make independent reproduction possible without access to the prior branch. To rerun with lawfully held local snapshot bytes, put the three named raw files in the local `.local` directory under a scratch `PRIOR`. Compare each raw SHA-256 with [snapshot-provenance.json](snapshot-provenance.json). Current official pages can drift. Results from changed bytes are a separate reconstruction and cannot confirm the pinned run.

```sh
mkdir -p "$PRIOR/.local"
cp "$WORK/snapshot-provenance.json" "$PRIOR/provenance.json"
# Place matching local a1-a2.html, b1-b2.html and c1-c2.html in "$PRIOR/.local".
python3 "$WORK/prior-extractor.py" "$PRIOR/.local" "$PRIOR/.local/extracted"
```

This procedure carries no protected source bytes. The executor verified raw-to-index equality against the independently stored earlier extracts as well. Anyone rerunning from the same raw files can verify the table, cell and unit counts and published decision locators. Each reviewed single unit exposes its page/table and pinned line/column. Exact-label and navigation groups expose selection rule, table, count, extreme stable IDs and SHA-256 over sorted locators. The dense per-unit ledger stays local and has no verbatim source text. The local reviewer can select any remaining row by disposition, level and chapter from `.local/semantic-ledger.local.json`.
