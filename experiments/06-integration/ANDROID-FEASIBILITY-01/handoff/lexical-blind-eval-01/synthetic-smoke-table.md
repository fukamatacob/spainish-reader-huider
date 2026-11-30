# Input-only synthetic smoke

Input SHA-256: `0c7b689bedaf0aed74ed9db200d825405aea3eda0b3c42979bca31fa6faf5787`; 4 cases.

| Config | Evaluation candidate | Case | Source | Selection | MT | Candidate | Result |
|---|---|---|---:|---:|---:|---:|---|
| A | A | SYN-001 | OK | OK | OK | OK | PASS |
| A | A | SYN-002 | OK | OK | OK | OK | PASS |
| A | A | SYN-003 | OK | OK | OK | OK | PASS |
| A | A | SYN-004 | OK | OK | OK | OK | PASS |
| B-INT8 | B | SYN-001 | OK | OK | OK | OK | PASS |
| B-INT8 | B | SYN-002 | OK | OK | OK | OK | PASS |
| B-INT8 | B | SYN-003 | OK | OK | OK | OK | PASS |
| B-INT8 | B | SYN-004 | OK | OK | OK | OK | PASS |
| B-FP32 | C | SYN-001 | OK | OK | OK | OK | PASS |
| B-FP32 | C | SYN-002 | OK | OK | OK | OK | PASS |
| B-FP32 | C | SYN-003 | OK | OK | OK | OK | PASS |
| B-FP32 | C | SYN-004 | OK | OK | OK | OK | PASS |

All 12 records match the accepted Android records: **YES**.
