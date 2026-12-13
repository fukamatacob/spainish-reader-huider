# GRAMMAR-REFERENCE-INVENTORY-02

Research for [#142](https://github.com/fukamatacob/spainish-reader-huider/issues/142#issuecomment-7682203878), based on `22b9fbfc37bc01b45283d6bd0313a501236778cf`.

- [Findings and counting method](REPORT.md)
- [Topic catalog](catalog.json), [legacy crosswalk](legacy-crosswalk.json), [counts](counts.json)
- [Academic evidence](academic.tsv), [chapter coverage](academic-coverage.tsv), [split and merge decisions](cases.json)
- [Proposed production queue](queue.json), [handoff and evaluation plan](PRODUCTION.md)
- [Verification output](verification.txt)

## Reproduce

Run from the root of this checkout. `PRIOR` must point to the existing local `experiments/grammar-inventory-feasibility-01` directory with its pinned source snapshots. The runner checks the source hashes against the prior manifest and requires the prior accepted artifacts in this checkout. It makes no network requests and uses Python's standard library.

```sh
WORK=experiments/grammar-reference-inventory-02
RUN=$(mktemp -d)
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s "$WORK" -v
python3 "$WORK/inventory.py" --prior "$PRIOR" --out "$RUN/local" --public "$RUN/public"
for file in catalog.json counts.json legacy-crosswalk.json queue.json; do
  diff -u "$WORK/$file" "$RUN/public/$file" || exit 1
done
```

The local ledger reconstructs each disposition by snapshot, table, cell and source locator. Its records include the level, parent, rule and candidate topic IDs. Keep this dense correspondence with the source snapshots local. The committed catalog contains original concept boundaries and table-level locators, without the source text.
