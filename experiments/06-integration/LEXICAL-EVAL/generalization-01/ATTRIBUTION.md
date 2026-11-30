# Source attribution and licence

This checkpoint contains tooling, counts, source identifiers and word-form
metadata derived from:

- **Universal Dependencies Spanish-GSD**, release **UD 2.18**, tag `r2.18`,
  commit `6364fa8cf5420ff7156e6b383d25936d759c68a3`, tree
  `8e204a96b3b71ef276525f17728561c224ff081d`.
- Repository: <https://github.com/UniversalDependencies/UD_Spanish-GSD>
- Documentation: <https://universaldependencies.org/treebanks/es_gsd/index.html>
- Licence: **Creative Commons Attribution-ShareAlike 4.0 International**
  (CC BY-SA 4.0), <https://creativecommons.org/licenses/by-sa/4.0/>.

The treebank README states that the UD annotations are licensed under CC BY-SA
4.0 and that Google claims no ownership or copyright of the underlying content.
No separate legal conclusion about the underlying text is made here.

Modifications for Reader Huider: sentence eligibility filtering, deterministic
selection, orthographic surface/UTF-16 mapping, and reviewer metadata. No source
sentence was rewritten, paraphrased or generated.

The source checkout `.ud-source/` is local and ignored. No full corpus download,
model weights, cache or virtual environment is committed. The A2 dataset
(`generalization-input.jsonl`, `reviewer-metadata.jsonl`, manifest and review ZIP)
is kept **local only** and is not placed in public Git history. The public branch
contains tooling, documentation, licence evidence, source identifiers,
non-sentence audit metadata and hashes.

The licence texts are preserved under `licenses/`.
