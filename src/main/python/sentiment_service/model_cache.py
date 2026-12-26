"""Tells whether the model is already on disk, without importing any Hugging Face library.

Those libraries read HF_HUB_OFFLINE once, when imported, so the answer is needed before that.
"""
import os
from pathlib import Path

_REQUIRED_FILES = ("config.json", "vocab.json", "merges.txt")
_WEIGHT_FILES = ("model.safetensors", "pytorch_model.bin")


def is_cached(model_name, hub_cache=None):
    snapshots = Path(hub_cache or _default_hub_cache()) / f"models--{model_name.replace('/', '--')}" / "snapshots"
    return any(
        all((snapshot / name).exists() for name in _REQUIRED_FILES)
        and any((snapshot / name).exists() for name in _WEIGHT_FILES)
        for snapshot in snapshots.glob("*")
    )


def _default_hub_cache():
    home = os.environ.get("HF_HOME") or Path.home() / ".cache" / "huggingface"
    return os.environ.get("HF_HUB_CACHE") or Path(home) / "hub"
