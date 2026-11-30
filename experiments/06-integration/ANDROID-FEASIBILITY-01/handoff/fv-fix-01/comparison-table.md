# FV-FIX-01 post-fix comparison

104 accepted cases (100 development + 4 synthetic); post-fix 104 predictions are identical to the accepted current Android predictions (0/312 differences).

| Configuration | Total | OK | ABSTAIN | ERROR | OK coverage | Functional desktop parity | MT parity | Selection parity | Raw pair parity |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| A | 104 | 97 | 7 | 0 | 93.3% | 102/104 | 102/104 | 104/104 | n/a |
| B-INT8 | 104 | 94 | 10 | 0 | 90.4% | 103/104 | 102/104 | 104/104 | 95/104 |
| B-FP32 | 104 | 93 | 11 | 0 | 89.4% | 103/104 | 102/104 | 104/104 | 103/104 |

| Android pair | Prediction differences | Selected-span differences | Abstention differences |
|---|---:|---:|---:|
| A vs B-INT8 | 35 | 35 | 11 |
| B-INT8 vs B-FP32 | 1 | 1 | 1 |
| A vs B-FP32 | 36 | 36 | 12 |

Desktop reference pairwise: A vs B 36, B vs C 1, A vs C 37. Known platform-specific differences remain as in the accepted functional verification.
