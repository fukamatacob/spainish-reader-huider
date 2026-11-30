#!/usr/bin/env python3
"""Record pinned SimAlign/mBERT identity without loading the model."""

from __future__ import annotations

import hashlib
import json
import platform
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
MODEL_DIR = BASE_DIR / ".model-cache" / "bert-base-multilingual-cased"
EXPECTED_MODEL_FILES = {
    "config.json",
    "vocab.txt",
    "tokenizer.json",
    "tokenizer_config.json",
    "model.safetensors",
    "README.md",
    ".gitattributes",
}


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> int:
    protocol_path = BASE_DIR / "protocol.json"
    protocol = json.loads(protocol_path.read_text(encoding="utf-8"))
    files = []
    total = 0
    for name in sorted(EXPECTED_MODEL_FILES):
        path = MODEL_DIR / name
        if not path.exists():
            raise SystemExit(f"missing model file: {path}")
        size = path.stat().st_size
        files.append({"path": name, "bytes": size, "sha256": sha256(path)})
        total += size
    weights = next(item for item in files if item["path"] == "model.safetensors")
    if weights["sha256"] != protocol["model"]["weights_sha256"]:
        raise SystemExit("model weights hash does not match protocol")
    if weights["bytes"] != protocol["model"]["weights_bytes"]:
        raise SystemExit("model weights size does not match protocol")

    import importlib.metadata

    import torch
    import transformers
    import regex
    import numpy
    import scipy
    import sklearn

    upstream = subprocess.run(
        ["git", "-C", str(BASE_DIR / ".simalign-src"), "rev-parse", "HEAD"],
        check=False,
        capture_output=True,
        text=True,
    ).stdout.strip()
    upstream_tree = subprocess.run(
        ["git", "-C", str(BASE_DIR / ".simalign-src"), "rev-parse", "HEAD^{tree}"],
        check=False,
        capture_output=True,
        text=True,
    ).stdout.strip()

    evidence = {
        "schema_version": "simalign-model-evidence-v1",
        "generated_at_utc": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z"),
        "experiment_id": "SIMALIGN-DESKTOP-01",
        "upstream": {
            "repository": "https://github.com/cisnlp/simalign",
            "commit": upstream,
            "tree": upstream_tree,
            "package": protocol["upstream"]["package"],
            "license": "MIT",
            "license_file": {
                "path": "licenses/SIMALIGN-MIT.txt",
                "sha256": sha256(BASE_DIR / "licenses" / "SIMALIGN-MIT.txt"),
            },
            "compatibility_patches": [],
            "loading": protocol["upstream"]["loading"],
        },
        "model": {
            "repo_id": protocol["model"]["repo_id"],
            "revision": protocol["model"]["revision"],
            "license": protocol["model"]["license"],
            "license_evidence": {
                "model_card": {
                    "path": "licenses/BERT-BASE-MULTILINGUAL-CASED-README.md",
                    "sha256": sha256(BASE_DIR / "licenses" / "BERT-BASE-MULTILINGUAL-CASED-README.md"),
                    "field": "license: apache-2.0",
                },
                "apache_license_text": {
                    "path": "licenses/APACHE-2.0.txt",
                    "sha256": sha256(BASE_DIR / "licenses" / "APACHE-2.0.txt"),
                    "source": "https://www.apache.org/licenses/LICENSE-2.0.txt",
                },
                "note": "The HF snapshot has no separate LICENSE file; the model card declares apache-2.0.",
            },
            "snapshot_dir": str(MODEL_DIR),
            "files": files,
            "total_bundle_bytes": total,
            "weights_bytes": weights["bytes"],
            "weights_sha256": weights["sha256"],
            "layer": protocol["model"]["layer"],
            "token_type": protocol["model"]["token_type"],
            "matching_methods": protocol["model"]["matching_methods"],
            "distortion": protocol["model"]["distortion"],
            "device": protocol["model"]["device"],
            "dtype": protocol["model"]["dtype"],
            "torch_threads": protocol["model"]["torch_threads"],
            "torch_interop_threads": protocol["model"]["torch_interop_threads"],
        },
        "runtime": {
            "python": platform.python_version(),
            "torch": torch.__version__,
            "transformers": transformers.__version__,
            "regex": regex.__version__,
            "numpy": numpy.__version__,
            "scipy": scipy.__version__,
            "scikit_learn": sklearn.__version__,
            "jsonschema": importlib.metadata.version("jsonschema"),
            "platform": platform.platform(),
            "machine": platform.machine(),
            "cpu_count": torch.get_num_threads(),
        },
        "hashes": {
            "protocol_sha256": sha256(protocol_path),
            "requirements_lock_sha256": sha256(BASE_DIR / "requirements.lock"),
        },
        "loading_verification": {
            "status": "verified by smoke",
            "smoke_command": ".venv/bin/python simalign_adapter.py --out-dir smoke --run-label smoke --case-ids LEF-0001,LEF-0004,LEF-0005,LEF-0011,LEF-0114 --warmup",
            "smoke_records_per_method": 5,
            "note": "Local snapshot loaded via AutoConfig/AutoModel/AutoTokenizer; actual upstream inference ran; no compatibility patch.",
        },
        "notes": [
            "Weights, the model cache and the virtual environment are not committed.",
            "The model revision is the HF commit resolved before first inference.",
            "This is desktop reference evidence, not a product integration or accuracy result.",
        ],
    }
    (BASE_DIR / "model-evidence.json").write_text(
        json.dumps(evidence, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"status": "OK", "model_files": len(files), "total_bundle_bytes": total}, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
