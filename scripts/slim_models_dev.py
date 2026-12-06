#!/usr/bin/env python3
"""Strip the bundled models.dev/api.json down to the fields Android reads.

The full upstream catalog is ~5.2 MB, but `ModelsDevApi.parseModelDevEntry`
(`src/android/app/src/main/java/com/openminis/app/provider/ModelsDevApi.kt`)
only reads a small subset of each model:

  model:    id, name, family, reasoning, reasoning_options, interleaved,
            modalities, limit{context, output}, cost{output}, release_date
  provider: id, name, api, models

Everything else — description (one per model, the bulk of the bytes),
attachment, tool_call, structured_output, temperature, knowledge,
last_updated, open_weights, canonical_model_id, provider, status,
experimental, limit.input, cost.input/cache_read, and the provider-level
env/npm/doc — is parsed by nobody and only costs APK size, asset-parse
time and transient memory (raw string + JSONObject tree).

Usage:
    python3 scripts/slim_models_dev.py [path/to/models-dev-api.json]

With no argument it slims the Android asset in place. The download
(`scripts/update_models_dev.sh`) fetches the full catalog straight into
the Android asset, then runs this on it after every refresh so a catalog
update can never silently restore the stripped fields.

Safety: the slimmed file must still parse with `ModelsDevApi.parseRegistry`
and resolve identically — guarded by
`ModelsDevNormalizationTest.bundled catalog is slimmed to parser-used fields only`
plus the existing bundled-catalog resolution tests. If the parser ever
starts reading a new field, add it to KEEP_MODEL_FIELDS / KEEP_LIMIT_FIELDS
/ KEEP_COST_FIELDS / KEEP_PROVIDER_FIELDS below FIRST, then re-run.
"""

import json
import sys
from pathlib import Path

# Exactly the fields ModelsDevApi.parseProviderEntry / parseModelDevEntry read.
KEEP_PROVIDER_FIELDS = {"id", "name", "api", "models"}
KEEP_MODEL_FIELDS = {
    "id", "name", "family", "reasoning", "reasoning_options",
    "interleaved", "modalities", "limit", "cost", "release_date",
}
KEEP_LIMIT_FIELDS = {"context", "output"}  # parser reads limit.context/output only
KEEP_COST_FIELDS = {"output"}  # parser reads cost.output only (ModelReleaseIndex tie-break)


def slim(catalog: dict) -> dict:
    out = {}
    for provider_key, provider in catalog.items():
        slim_provider = {
            k: v for k, v in provider.items() if k in KEEP_PROVIDER_FIELDS
        }
        models = {}
        for model_key, model in provider.get("models", {}).items():
            slim_model = {
                k: v for k, v in model.items() if k in KEEP_MODEL_FIELDS
            }
            if "limit" in slim_model and isinstance(slim_model["limit"], dict):
                slim_model["limit"] = {
                    k: v
                    for k, v in slim_model["limit"].items()
                    if k in KEEP_LIMIT_FIELDS
                }
            if "cost" in slim_model and isinstance(slim_model["cost"], dict):
                slim_model["cost"] = {
                    k: v
                    for k, v in slim_model["cost"].items()
                    if k in KEEP_COST_FIELDS
                }
            models[model_key] = slim_model
        slim_provider["models"] = models
        out[provider_key] = slim_provider
    return out


def main() -> int:
    repo = Path(__file__).resolve().parent.parent
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else (
        repo / "src/android/app/src/main/assets/models-dev-api.json"
    )
    raw = target.read_bytes()
    catalog = json.loads(raw)
    providers = len(catalog)
    models = sum(len(p.get("models", {})) for p in catalog.values())
    slimmed = slim(catalog)
    # Same style as the upstream file: compact separators, original key order.
    text = json.dumps(slimmed, separators=(",", ":"), ensure_ascii=False)
    target.write_text(text, encoding="utf-8")
    print(
        f"slimmed {target}: {len(raw)} -> {len(text.encode('utf-8'))} bytes "
        f"(-{len(raw) - len(text.encode('utf-8'))}), "
        f"{providers} providers, {models} models kept"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
