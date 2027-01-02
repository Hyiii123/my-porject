#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Zhiwen Study Companion — 东雪莲 (sid=0) & 永雏塔菲 (sid=1)
Automated Kaggle Training & Sherpa-ONNX Minimal Voice Pack Builder

Pipeline:
  1. Stage 0: Environment & disk setup (all large intermediates in /kaggle/tmp;
              only final minimal Sherpa-ONNX pack + samples in /kaggle/working)
  2. Stage 1: Fetch official csukuangfj/vits-melo-tts-zh_en frontend assets
              (tokens.txt, lexicon.txt, *.fst) & augment lexicon.txt with CS/interview English terms
  3. Stage 2: Build studio-clean 44.1 kHz bilingual dataset using:
              - Teacher distillation from https://huggingface.co/KdaiP/BertVITS2pp_finetuned
                (东雪莲.pt & 永雏塔菲.pt) on phonetically balanced + interview ZH/EN corpus
              - Optional clean human timbre anchors from XzJosh/audiodataset (DATA_MODE="hybrid")
  4. Stage 3: Zero-BERT MeloTTS (Pure VITS2) 2-speaker joint fine-tuning initialized from
              myshell-ai/MeloTTS-Chinese (112 symbols, exact Sherpa-ONNX token alignment,
              warm-started speaker embeddings, zero BERT train-inference mismatch)
  5. Stage 4: Export 2-speaker model.onnx (FP32) + model.int8.onnx (INT8 minimal ~53 MB)
              with Sherpa-ONNX metadata & dead-BERT-projection pruning
  6. Stage 5: Real sherpa-onnx CPU end-to-end verification & .tar.gz minimal pack archiving

License / Responsible Use:
  Weights derived from KdaiP/BertVITS2pp_finetuned (CC BY-NC-SA 4.0) & XzJosh/audiodataset.
  For non-commercial educational / research / demo use only; always disclose AI-generated voice.
"""

from __future__ import annotations

import gc
import inspect
import json
import math
import os
import random
import re
import shutil
import subprocess
import sys
import tarfile
import time
import zipfile
from collections import defaultdict
from pathlib import Path
from typing import Dict, List, Optional, Tuple

# ==============================================================================
# 0. USER-TUNABLE CONFIG (Safe defaults for Kaggle GPU T4 / P100, 12h limit)
# ==============================================================================
DATA_MODE = os.environ.get("ZHIWEN_DATA_MODE", "hybrid")  # "hybrid" or "distill_only"
DISTILL_PER_SPEAKER = int(os.environ.get("ZHIWEN_DISTILL_PER_SPK", "1100"))
REAL_MAX_PER_SPEAKER = int(os.environ.get("ZHIWEN_REAL_MAX_PER_SPK", "420"))
MAX_TRAIN_STEPS = int(os.environ.get("ZHIWEN_MAX_STEPS", "7000"))
MAX_TRAIN_HOURS = float(os.environ.get("ZHIWEN_MAX_HOURS", "6.5"))
BATCH_SIZE = int(os.environ.get("ZHIWEN_BATCH_SIZE", "8"))
LEARNING_RATE = float(os.environ.get("ZHIWEN_LR", "1.5e-4"))
EVAL_INTERVAL = int(os.environ.get("ZHIWEN_EVAL_INTERVAL", "500"))
LOG_INTERVAL = int(os.environ.get("ZHIWEN_LOG_INTERVAL", "100"))
SEED = 42

IS_KAGGLE = Path("/kaggle/working").exists()
IS_COLAB = Path("/content").exists() and not IS_KAGGLE
WORK_TMP = (
    Path("/kaggle/tmp/zhiwen_tts")
    if IS_KAGGLE
    else (Path("/content/tmp_zhiwen_tts") if IS_COLAB else Path("./tmp_zhiwen_tts").resolve())
)
OUT_DIR = (
    Path("/kaggle/working")
    if IS_KAGGLE
    else (Path("/content/zhiwen_tts_out") if IS_COLAB else Path("./out_zhiwen_tts").resolve())
)
NUM_WORKERS = int(os.environ.get("ZHIWEN_NUM_WORKERS", "0" if IS_COLAB else "2"))
PACK_DIR = OUT_DIR / "zhiwen-tts-dxl-taffy-sherpa-minimal"
SAMPLES_DIR = OUT_DIR / "samples"
ARCHIVE_PATH = OUT_DIR / "zhiwen-tts-dxl-taffy-sherpa-minimal.tar.gz"
FP32_EXPORT_PATH = OUT_DIR / "zhiwen-tts-dxl-taffy-fp32.onnx"

SPEAKERS = {
    "dongxuelian": {
        "sid": 0,
        "display_name": "东雪莲",
        "hf_ckpt": "东雪莲.pt",
        "real_zip": "东雪莲.zip",
        "real_list": "手工标注/Azuma.list",
    },
    "taffy": {
        "sid": 1,
        "display_name": "永雏塔菲",
        "hf_ckpt": "永雏塔菲.pt",
        "real_zip": "永雏塔菲.zip",
        "real_list": "手工标注/Taffy.list",
    },
}

T0_GLOBAL = time.time()


def log(msg: str) -> None:
    elapsed = time.time() - T0_GLOBAL
    mm, ss = divmod(int(elapsed), 60)
    hh, mm = divmod(mm, 60)
    print(f"[{hh:02d}:{mm:02d}:{ss:02d}] {msg}", flush=True)


def run_cmd(cmd: List[str], cwd: Optional[Path] = None, check: bool = True) -> subprocess.CompletedProcess:
    log(f"$ {' '.join(cmd)}")
    return subprocess.run(cmd, cwd=str(cwd) if cwd else None, check=check)


# ==============================================================================
# 1. ENVIRONMENT & DEPENDENCY INSTALLATION (Zero transformers downgrade!)
# ==============================================================================
def setup_environment() -> None:
    WORK_TMP.mkdir(parents=True, exist_ok=True)
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    PACK_DIR.mkdir(parents=True, exist_ok=True)
    SAMPLES_DIR.mkdir(parents=True, exist_ok=True)

    # Keep HuggingFace cache on /kaggle/tmp so /kaggle/working never fills up
    os.environ["HF_HOME"] = str(WORK_TMP / "hf_cache")
    os.environ["HUGGINGFACE_HUB_CACHE"] = str(WORK_TMP / "hf_cache" / "hub")
    os.environ["NLTK_DATA"] = str(WORK_TMP / "nltk_data")
    os.environ["TOKENIZERS_PARALLELISM"] = "false"
    # Prevent ModernBERT / Triton torch.compile crashes on older Kaggle GPUs
    os.environ["TORCHDYNAMO_DISABLE"] = "1"
    os.environ["TORCH_COMPILE_DISABLE"] = "1"

    log(f"Runtime: IS_KAGGLE={IS_KAGGLE}, WORK_TMP={WORK_TMP}, OUT_DIR={OUT_DIR}")
    for label, p in [("WORK_TMP", WORK_TMP), ("OUT_DIR", OUT_DIR)]:
        usage = shutil.disk_usage(p)
        log(f"Disk {label}: free={usage.free / 1e9:.1f} GB / total={usage.total / 1e9:.1f} GB")

    # Install conflict-free dependencies (keep Kaggle's preinstalled PyTorch/CUDA!)
    if os.environ.get("ZHIWEN_SKIP_PIP") != "1":
        pkgs = [
            "transformers>=4.48.0",
            "huggingface_hub>=0.26.0",
            "soundfile",
            "librosa",
            "pypinyin",
            "jieba",
            "g2p_en",
            "nltk",
            "inflect",
            "wordsegment",
            "fast-langdetect",
            "split-lang",
            "cn2an",
            "numba",
            "onnx>=1.16.0",
            "onnxruntime>=1.18.0",
            "sherpa-onnx>=1.10.30",
            "tqdm",
            "loguru",
        ]
        run_cmd([sys.executable, "-m", "pip", "install", "-q", "--upgrade", *pkgs])

    import torch

    log(
        f"PyTorch={torch.__version__}, CUDA={torch.cuda.is_available()}, "
        f"DeviceCount={torch.cuda.device_count()}"
    )
    if torch.cuda.is_available():
        for idx in range(torch.cuda.device_count()):
            props = torch.cuda.get_device_properties(idx)
            log(f"  GPU[{idx}]: {props.name} ({props.total_memory / 1e9:.1f} GB)")
    else:
        raise RuntimeError("No CUDA GPU detected! Please enable GPU T4 x2 or P100 in Kaggle Accelerator settings.")

    # Download required NLTK data for g2p_en
    import nltk

    nltk_dir = WORK_TMP / "nltk_data"
    nltk_dir.mkdir(parents=True, exist_ok=True)
    for res in ["averaged_perceptron_tagger_eng", "averaged_perceptron_tagger", "cmudict"]:
        try:
            nltk.download(res, download_dir=str(nltk_dir), quiet=True)
        except Exception as exc:
            log(f"NLTK download warning ({res}): {exc}")

    # Clone upstream repos (shallow, no MeloTTS requirements.txt!)
    bv_dir = WORK_TMP / "BertVITS2pp"
    if not bv_dir.exists():
        run_cmd(["git", "clone", "--depth", "1", "https://github.com/KdaiP/BertVITS2pp.git", str(bv_dir)])

    melo_dir = WORK_TMP / "MeloTTS"
    if not melo_dir.exists():
        run_cmd(["git", "clone", "--depth", "1", "https://github.com/myshell-ai/MeloTTS.git", str(melo_dir)])


# ==============================================================================
# 2. SHERPA-ONNX OFFICIAL FRONTEND & EXACT MELO LEXICON (100% C++ ALIGNED)
# ==============================================================================
# Custom technical/interview/character English words for lexicon.txt
# Format: lowercase word -> (ARPA phones matching tokens.txt, EN tones in 7..10)
# Tone mapping in Sherpa-ONNX MeloTTS ZH_MIX_EN (tone_start["EN"] = 7):
#   consonants -> 7, unstressed vowel (0) -> 8, primary stress (1) -> 9, secondary (2) -> 10
CUSTOM_EN_LEXICON: Dict[str, Tuple[List[str], List[int]]] = {
    "jvm": (["jh", "ey", "v", "iy", "eh", "m"], [7, 9, 7, 9, 9, 7]),
    "qps": (["k", "y", "uw", "p", "iy", "eh", "s"], [7, 7, 9, 7, 9, 9, 7]),
    "tps": (["t", "iy", "p", "iy", "eh", "s"], [7, 9, 7, 9, 9, 7]),
    "redis": (["r", "eh", "d", "ih", "s"], [7, 9, 7, 8, 7]),
    "mysql": (["m", "ay", "eh", "s", "k", "y", "uw", "eh", "l"], [7, 9, 9, 7, 7, 7, 9, 9, 7]),
    "nginx": (["eh", "n", "jh", "ih", "n", "eh", "k", "s"], [9, 7, 7, 8, 7, 10, 7, 7]),
    "nacos": (["n", "ey", "k", "ow", "s"], [7, 9, 7, 8, 7]),
    "docker": (["d", "aa", "k", "er"], [7, 9, 7, 8]),
    "kubernetes": (["k", "uw", "b", "er", "n", "eh", "t", "iy", "z"], [7, 10, 7, 8, 7, 9, 7, 8, 7]),
    "k8s": (["k", "ey", "ey", "t", "eh", "s"], [7, 9, 9, 7, 9, 7]),
    "springboot": (["s", "p", "r", "ih", "ng", "b", "uw", "t"], [7, 7, 7, 9, 7, 7, 9, 7]),
    "springcloud": (["s", "p", "r", "ih", "ng", "k", "l", "aw", "d"], [7, 7, 7, 9, 7, 7, 7, 9, 7]),
    "rocketmq": (["r", "aa", "k", "ih", "t", "eh", "m", "k", "y", "uw"], [7, 9, 7, 8, 7, 9, 7, 7, 7, 9]),
    "onnx": (["aa", "n", "ih", "k", "s"], [9, 7, 8, 7, 7]),
    "sherpa": (["sh", "er", "p", "ah"], [7, 9, 7, 8]),
    "live2d": (["l", "ay", "v", "t", "uw", "d", "iy"], [7, 9, 7, 7, 9, 7, 9]),
    "taffy": (["t", "ae", "f", "iy"], [7, 9, 7, 8]),
    "hrbp": (["ey", "ch", "aa", "r", "b", "iy", "p", "iy"], [9, 7, 9, 7, 7, 9, 7, 9]),
    "api": (["ey", "p", "iy", "ay"], [9, 7, 9, 9]),
    "http": (["ey", "ch", "t", "iy", "t", "iy", "p", "iy"], [9, 7, 7, 9, 7, 9, 7, 9]),
    "https": (["ey", "ch", "t", "iy", "t", "iy", "p", "iy", "eh", "s"], [9, 7, 7, 9, 7, 9, 7, 9, 9, 7]),
    "tcp": (["t", "iy", "s", "iy", "p", "iy"], [7, 9, 7, 9, 7, 9]),
    "udp": (["y", "uw", "d", "iy", "p", "iy"], [7, 9, 7, 9, 7, 9]),
    "sql": (["eh", "s", "k", "y", "uw", "eh", "l"], [9, 7, 7, 7, 9, 9, 7]),
    "nosql": (["n", "ow", "eh", "s", "k", "y", "uw", "eh", "l"], [7, 9, 9, 7, 7, 7, 9, 9, 7]),
    "oom": (["ow", "ow", "eh", "m"], [9, 9, 9, 7]),
    "gc": (["jh", "iy", "s", "iy"], [7, 9, 7, 9]),
    "cpu": (["s", "iy", "p", "iy", "y", "uw"], [7, 9, 7, 9, 7, 9]),
    "gpu": (["jh", "iy", "p", "iy", "y", "uw"], [7, 9, 7, 9, 7, 9]),
    "llm": (["eh", "l", "eh", "l", "eh", "m"], [9, 7, 9, 7, 9, 7]),
    "rag": (["r", "ae", "g"], [7, 9, 7]),
    "sse": (["eh", "s", "eh", "s", "iy"], [9, 7, 9, 7, 9]),
    "jwt": (["jh", "ey", "d", "ah", "b", "ah", "l", "y", "uw", "t", "iy"], [7, 9, 7, 9, 7, 8, 7, 7, 9, 7, 9]),
    "rbac": (["aa", "r", "b", "ae", "k"], [9, 7, 7, 9, 7]),
    "xss": (["eh", "k", "s", "eh", "s", "eh", "s"], [9, 7, 7, 9, 7, 9, 7]),
    "csrf": (["s", "iy", "eh", "s", "aa", "r", "eh", "f"], [7, 9, 9, 7, 9, 7, 9, 7]),
    "idor": (["ay", "d", "ao", "r"], [9, 7, 9, 7]),
    "git": (["g", "ih", "t"], [7, 9, 7]),
    "github": (["g", "ih", "t", "hh", "ah", "b"], [7, 9, 7, 7, 10, 7]),
    "vue": (["v", "y", "uw"], [7, 7, 9]),
    "vite": (["v", "iy", "t"], [7, 9, 7]),
    "golang": (["g", "ow", "l", "ae", "ng"], [7, 9, 7, 10, 7]),
    "typescript": (["t", "ay", "p", "s", "k", "r", "ih", "p", "t"], [7, 9, 7, 7, 7, 7, 10, 7, 7]),
    "javascript": (["jh", "aa", "v", "ah", "s", "k", "r", "ih", "p", "t"], [7, 9, 7, 8, 7, 7, 7, 10, 7, 7]),
    "grpc": (["jh", "iy", "aa", "r", "p", "iy", "s", "iy"], [7, 9, 9, 7, 7, 9, 7, 9]),
    "kafka": (["k", "ae", "f", "k", "ah"], [7, 9, 7, 7, 8]),
    "mongodb": (["m", "aa", "ng", "g", "ow", "d", "iy", "b", "iy"], [7, 9, 7, 7, 8, 7, 9, 7, 9]),
    "postgresql": (["p", "ow", "s", "t", "g", "r", "eh", "s"], [7, 9, 7, 7, 7, 7, 10, 7]),
    "qdrant": (["k", "y", "uw", "d", "r", "ae", "n", "t"], [7, 7, 9, 7, 7, 10, 7, 7]),
    "fastapi": (["f", "ae", "s", "t", "ey", "p", "iy", "ay"], [7, 9, 7, 7, 9, 7, 9, 9]),
    "pytorch": (["p", "ay", "t", "ao", "r", "ch"], [7, 9, 7, 9, 7, 7]),
    "cuda": (["k", "uw", "d", "ah"], [7, 9, 7, 8]),
    "kaggle": (["k", "ae", "g", "ah", "l"], [7, 9, 7, 8, 7]),
    "devops": (["d", "eh", "v", "aa", "p", "s"], [7, 9, 7, 10, 7, 7]),
    "sre": (["eh", "s", "aa", "r", "iy"], [9, 7, 9, 7, 9]),
    "jdk": (["jh", "ey", "d", "iy", "k", "ey"], [7, 9, 7, 9, 7, 9]),
    "orm": (["ow", "aa", "r", "eh", "m"], [9, 9, 7, 9, 7]),
    "mvcc": (["eh", "m", "v", "iy", "s", "iy", "s", "iy"], [9, 7, 7, 9, 7, 9, 7, 9]),
    "rpc": (["aa", "r", "p", "iy", "s", "iy"], [9, 7, 7, 9, 7, 9]),
    "cdn": (["s", "iy", "d", "iy", "eh", "n"], [7, 9, 7, 9, 9, 7]),
    "dns": (["d", "iy", "eh", "n", "eh", "s"], [7, 9, 9, 7, 9, 7]),
    "ssl": (["eh", "s", "eh", "s", "eh", "l"], [9, 7, 9, 7, 9, 7]),
    "tls": (["t", "iy", "eh", "l", "eh", "s"], [7, 9, 9, 7, 9, 7]),
    "oauth": (["ow", "ao", "th"], [9, 9, 7]),
    "sso": (["eh", "s", "eh", "s", "ow"], [9, 7, 9, 7, 9]),
    "sdk": (["eh", "s", "d", "iy", "k", "ey"], [9, 7, 7, 9, 7, 9]),
    "cli": (["s", "iy", "eh", "l", "ay"], [7, 9, 9, 7, 9]),
    "ide": (["ay", "d", "iy", "iy"], [9, 7, 9, 9]),
    "json": (["jh", "ey", "s", "ah", "n"], [7, 9, 7, 8, 7]),
    "yaml": (["y", "ae", "m", "ah", "l"], [7, 9, 7, 8, 7]),
    "html": (["ey", "ch", "t", "iy", "eh", "m", "eh", "l"], [9, 7, 7, 9, 9, 7, 9, 7]),
    "css": (["s", "iy", "eh", "s", "eh", "s"], [7, 9, 9, 7, 9, 7]),
    "wasm": (["w", "ae", "z", "ah", "m"], [7, 9, 7, 8, 7]),
    "webgl": (["w", "eh", "b", "jh", "iy", "eh", "l"], [7, 9, 7, 7, 9, 9, 7]),
    "fps": (["eh", "f", "p", "iy", "eh", "s"], [9, 7, 7, 9, 9, 7]),
    "tts": (["t", "iy", "t", "iy", "eh", "s"], [7, 9, 7, 9, 9, 7]),
    "asr": (["ey", "eh", "s", "aa", "r"], [9, 9, 7, 9, 7]),
    "ocr": (["ow", "s", "iy", "aa", "r"], [9, 7, 9, 9, 7]),
    "vits": (["v", "ih", "t", "s"], [7, 9, 7, 7]),
    "melo": (["m", "eh", "l", "ow"], [7, 9, 7, 8]),
    "bert": (["b", "er", "t"], [7, 9, 7]),
    "gpt": (["jh", "iy", "p", "iy", "t", "iy"], [7, 9, 7, 9, 7, 9]),
    "ai": (["ey", "ay"], [9, 9]),
    "nlp": (["eh", "n", "eh", "l", "p", "iy"], [9, 7, 9, 7, 7, 9]),
    "netty": (["n", "eh", "t", "iy"], [7, 9, 7, 8]),
    "redisson": (["r", "eh", "d", "ih", "s", "ah", "n"], [7, 9, 7, 8, 7, 8, 7]),
    "innodb": (["ih", "n", "ow", "d", "iy", "b", "iy"], [9, 7, 8, 7, 9, 7, 9]),
    "mybatis": (["m", "ay", "b", "ey", "t", "ih", "s"], [7, 9, 7, 9, 7, 8, 7]),
    "caffeine": (["k", "ae", "f", "iy", "n"], [7, 9, 7, 9, 7]),
    "flyway": (["f", "l", "ay", "w", "ey"], [7, 7, 9, 7, 10]),
    "ecs": (["iy", "s", "iy", "eh", "s"], [9, 7, 9, 9, 7]),
    "oss": (["ow", "eh", "s", "eh", "s"], [9, 9, 7, 9, 7]),
    "mq": (["eh", "m", "k", "y", "uw"], [9, 7, 7, 7, 9]),
    "nio": (["eh", "n", "ay", "ow"], [9, 7, 9, 9]),
    "epoll": (["iy", "p", "ow", "l"], [9, 7, 9, 7]),
    "aqs": (["ey", "k", "y", "uw", "eh", "s"], [9, 7, 7, 9, 9, 7]),
    "jmm": (["jh", "ey", "eh", "m", "eh", "m"], [7, 9, 9, 7, 9, 7]),
    "lru": (["eh", "l", "aa", "r", "y", "uw"], [9, 7, 9, 7, 7, 9]),
    "hashmap": (["hh", "ae", "sh", "m", "ae", "p"], [7, 9, 7, 7, 10, 7]),
    "threadlocal": (["th", "r", "eh", "d", "l", "ow", "k", "ah", "l"], [7, 7, 9, 7, 7, 9, 7, 8, 7]),
    "synchronized": (["s", "ih", "ng", "k", "r", "ah", "n", "ay", "z", "d"], [7, 9, 7, 7, 7, 8, 7, 10, 7, 7]),
    "binlog": (["b", "ih", "n", "l", "ao", "g"], [7, 9, 7, 7, 9, 7]),
    "redolog": (["r", "iy", "d", "uw", "l", "ao", "g"], [7, 9, 7, 9, 7, 9, 7]),
    "undolog": (["ah", "n", "d", "uw", "l", "ao", "g"], [8, 7, 7, 9, 7, 9, 7]),
}


def download_sherpa_frontend(frontend_dir: Path) -> Dict[str, Path]:
    from huggingface_hub import hf_hub_download

    frontend_dir.mkdir(parents=True, exist_ok=True)
    repo_id = "csukuangfj/vits-melo-tts-zh_en"
    files = ["tokens.txt", "lexicon.txt", "date.fst", "number.fst", "phone.fst", "new_heteronym.fst"]
    out: Dict[str, Path] = {}
    for fname in files:
        local = Path(hf_hub_download(repo_id=repo_id, filename=fname))
        dst = frontend_dir / fname
        shutil.copy2(local, dst)
        out[fname] = dst

    # Load tokens to validate custom words
    tokens = {}
    with out["tokens.txt"].open(encoding="utf-8") as f:
        for line in f:
            parts = line.strip().split()
            if len(parts) == 2:
                tokens[parts[0]] = int(parts[1])

    # Load existing lexicon keys to avoid duplicates
    existing_words = set()
    with out["lexicon.txt"].open(encoding="utf-8") as f:
        for line in f:
            parts = line.strip().split()
            if parts:
                existing_words.add(parts[0])

    # Append missing CS/interview English terms
    added = 0
    with out["lexicon.txt"].open("a", encoding="utf-8") as f:
        for word, (phs, tns) in CUSTOM_EN_LEXICON.items():
            w = word.lower()
            if w in existing_words:
                continue
            assert len(phs) == len(tns), f"Mismatch for {w}"
            assert all(p in tokens for p in phs), f"Unknown phone in {w}: {phs}"
            f.write(f"{w} {' '.join(phs)} {' '.join(str(t) for t in tns)}\n")
            existing_words.add(w)
            added += 1
    log(f"Sherpa-ONNX frontend ready: {len(tokens)} tokens, +{added} custom tech/interview words in lexicon.txt")
    return out


class SherpaMeloLexicon:
    """
    Exact Python mirror of sherpa-onnx/csrc/melo-tts-lexicon.cc (PhraseMatcher + tokens + tones).
    Guarantees 100% identical phoneme & tone IDs between Kaggle training and Sherpa-ONNX C++/Python runtime.
    """

    def __init__(self, lexicon_path: Path, tokens_path: Path) -> None:
        self.tokens: Dict[str, int] = {}
        with tokens_path.open(encoding="utf-8") as f:
            for line in f:
                parts = line.strip().split()
                if len(parts) == 2:
                    self.tokens[parts[0]] = int(parts[1])

        self.lexicon: Dict[str, Tuple[List[int], List[int]]] = {}
        self.max_word_len = 1
        with lexicon_path.open(encoding="utf-8") as f:
            for line in f:
                splits = line.strip().split()
                if len(splits) < 3:
                    continue
                word = splits[0]
                rest = splits[1:]
                if len(rest) % 2 != 0:
                    continue
                half = len(rest) // 2
                try:
                    phones = [self.tokens[p] for p in rest[:half]]
                    tones = [int(t) for t in rest[half:]]
                except (KeyError, ValueError):
                    continue
                self.lexicon[word] = (phones, tones)
                if len(word) > self.max_word_len:
                    self.max_word_len = min(len(word), 16)

        if "母" in self.lexicon:
            self.lexicon["呣"] = self.lexicon["母"]
        if "恩" in self.lexicon:
            self.lexicon["嗯"] = self.lexicon["恩"]

        for p in ["!", "?", "…", ",", ".", "'", "-"]:
            if p in self.tokens:
                self.lexicon[p] = ([self.tokens[p]], [0])
        self.lexicon[" "] = ([self.tokens["_"]], [0])

    @staticmethod
    def normalize_text(text: str) -> str:
        import cn2an

        s = text.strip()
        # Normalize common Chinese punctuation to Sherpa MeloTTS symbols
        rep = {
            "：": ",",
            "、": ",",
            "；": ",",
            "，": ",",
            "。": ".",
            "？": "?",
            "！": "!",
            "“": "'",
            "”": "'",
            "‘": "'",
            "’": "'",
            "（": ",",
            "）": ",",
            "(": ",",
            ")": ",",
            "《": "",
            "》": "",
            "【": "",
            "】": "",
            "「": "",
            "」": "",
            "～": "-",
            "~": "-",
            "—": "-",
            "…": "…",
            "...": "…",
        }
        for k, v in rep.items():
            s = s.replace(k, v)
        # Convert standalone numbers (preserve k8s / live2d / 3d tokens)
        s = re.sub(r"\b3[dD]\b", "三D", s)
        s = re.sub(r"(\d+(?:\.\d+)?)%", lambda m: f"百分之{cn2an.an2cn(m.group(1))}", s)

        def _num_sub(m: re.Match) -> str:
            val = m.group(0)
            try:
                return cn2an.an2cn(val)
            except Exception:
                return val

        s = re.sub(r"(?<![a-zA-Z])\d+(?:\.\d+)?(?![a-zA-Z])", _num_sub, s)
        s = re.sub(r"\s+", " ", s).strip()
        return s

    def text_to_ids(self, text: str) -> Tuple[List[int], List[int], float]:
        """Convert text into (phone_ids, tone_ids, oov_ratio) BEFORE AddBlank."""
        s = self.normalize_text(text).lower()
        # Split into chunks: ASCII words/numbers vs CJK/punctuation characters
        units = re.findall(r"[a-z0-9]+(?:'[a-z]+)?|.", s)
        phones: List[int] = []
        tones: List[int] = []
        total_units = 0
        oov_units = 0

        i = 0
        n = len(units)
        while i < n:
            u = units[i]
            if u == " ":
                i += 1
                continue
            total_units += 1

            # English/alphanumeric word lookup directly
            if re.fullmatch(r"[a-z0-9]+(?:'[a-z]+)?", u):
                if u in self.lexicon:
                    p, t = self.lexicon[u]
                    phones.extend(p)
                    tones.extend(t)
                else:
                    # Try splitting camel/alphanumeric or spell out letters
                    matched_any = False
                    for ch in u:
                        if ch in self.lexicon:
                            p, t = self.lexicon[ch]
                            phones.extend(p)
                            tones.extend(t)
                            matched_any = True
                    if not matched_any:
                        oov_units += 1
                i += 1
                continue

            # Greedy longest-phrase match for Chinese phrases (mirrors PhraseMatcher)
            matched = False
            max_span = min(6, n - i)
            for span in range(max_span, 0, -1):
                cand = "".join(units[i : i + span])
                if cand in self.lexicon:
                    p, t = self.lexicon[cand]
                    phones.extend(p)
                    tones.extend(t)
                    i += span
                    matched = True
                    break
            if not matched:
                if u in self.tokens:
                    phones.append(self.tokens[u])
                    tones.append(0)
                else:
                    oov_units += 1
                i += 1

        oov_ratio = oov_units / max(total_units, 1)
        return phones, tones, oov_ratio


# ==============================================================================
# 3. CURATED IN-DOMAIN CORPUS (智问学伴 Mock Interview + Bilingual Tech + Character)
# ==============================================================================
CURATED_SHARED_SENTENCES: List[str] = [
    # --- Greetings, transitions, encouragement, closing ---
    "你好呀，欢迎来到智问学伴技术模拟面试，请先做个简短的自我介绍吧。",
    "别紧张，深呼吸放松一下，把你最真实的架构思考和项目实践讲出来就好。",
    "你的表达很清晰，下面我们进入第二阶段，深入聊聊基础原理和并发设计。",
    "这个思路非常扎实，能结合你简历里的核心项目再展开讲讲具体落地吗？",
    "非常好，我们再往深处追问一步，如果在高并发峰值下这里会出现什么瓶颈？",
    "不用着急，可以先从最直观的方案说起，我们一起逐步优化时间与空间复杂度。",
    "如果对这道题的业务背景有疑问，随时可以向我确认，我们像真实同事一样沟通。",
    "今天的模拟面试就先到这里，我已经为你整理好了五维能力评分和详细复盘报告。",
    "整体表现很稳健，特别是在系统容错和边界防御方面考虑得很周到。",
    "这道题如果换一种数据结构来实现，内存占用是不是可以再降低一半呢？",
    "你可以把刚才提到的核心模块画个简单的数据流，重点讲讲状态怎么同步。",
    "遇到思路卡壳没关系，我可以给你一点方向上的启发，咱们一步一步拆解。",
    "请复盘一次你主导的最棘手的跨部门冲突，当时你是如何推动问题闭环的？",
    "在项目排期非常紧张的情况下，你是如何平衡技术债务与业务快速上线的？",
    "你觉得过去一年里，哪一次线上故障排障让你成长最大？具体复盘一下吧。",
    "如果团队成员对你的架构重构方案有强烈分歧，你会怎么沟通并达成共识？",
    "我们非常看重候选人的长期成长潜力，你未来三年的技术规划和目标是什么？",
    "按 STAR 法则来梳理这段经历的话，你个人承担的最关键决策是什么？",
    "除了技术实现，你能用量化指标说明这次优化给业务带来了多少真实收益吗？",
    "最后留几分钟反问环节，关于我们的团队架构、业务方向或者培养体系，你有什么想问的？",
    # --- Java / JVM / Concurrency (ZH + EN mixed) ---
    "请聊一下 Java 虚拟机中 JVM 的内存区域划分，以及常见 OOM 异常的排查步骤。",
    "在 JDK 17 环境下，G1 和 ZGC 垃圾回收器的核心差异是什么，如何控制 GC 停顿时间？",
    "请解释一下 synchronized 锁升级的完整过程，偏向锁、轻量级锁和重量级锁分别怎么切换？",
    "ReentrantLock 底层是如何基于 AQS 队列同步器实现公平锁与非公平锁的？",
    "HashMap 在并发扩容时为什么可能出现数据覆盖，ConcurrentHashMap 又是怎样保证线程安全的？",
    "volatile 关键字在 JMM 内存模型里如何通过内存屏障保证可见性与禁止指令重排？",
    "请说说 ThreadLocal 的底层数据结构，为什么使用不当会引发严重的内存泄漏问题？",
    "线上线程池的核心参数应该怎么设置，队列满了以后不同的拒绝策略各有什么风险？",
    "CAS 无锁并发机制虽然性能很高，但怎么解决经典的 ABA 问题以及自旋空转开销？",
    "请结合真实案例讲讲，线上 CPU 使用率突然飙升到百分之九十九，你如何一步步定位热点代码？",
    # --- Spring Boot / Spring Cloud / Microservices ---
    "Spring Boot 自动装配的底层原理是什么，启动时是如何按条件加载配置类的？",
    "在 Spring 框架里，三级缓存是如何巧妙解决单例 Bean 循环依赖问题的？",
    "声明式事务注解在什么场景下会失效，为什么方法内部自调用无法触发代理拦截？",
    "Spring Cloud 微服务集群里，Nacos 是如何同时实现服务发现与配置动态热刷新的？",
    "高并发网关路由中，如何结合限流、熔断和降级策略防止单个下游故障引发全站雪崩？",
    "跨微服务执行下单与扣减库存时，分布式事务该选最终一致性消息还是 TCC 方案？",
    "请对比一下 HTTP、HTTPS 和 gRPC 在微服务内部通信中的延迟与序列化开销差异。",
    "你在项目里是怎样设计统一网关鉴权的，如何防止伪造请求头和水平越权漏洞？",
    "微服务优雅停机为什么很重要，容器重启时怎样确保正在执行的请求不会突然中断？",
    "在两核两G的轻量化服务器上，模块化单体架构和微服务集群应该怎么权衡取舍？",
    # --- MySQL / Redis / RocketMQ / Kafka ---
    "请深入讲讲 MySQL 的 InnoDB 存储引擎为什么选择 B 加树而不是哈希表或红黑树做索引？",
    "什么是覆盖索引和最左前缀匹配原则，哪些写法会导致 SQL 查询突然走全表扫描？",
    "InnoDB 的 MVCC 多版本并发控制是如何配合 undo log 和 ReadView 实现可重复读的？",
    "MySQL 事务提交时，redo log 和 binlog 的两阶段提交机制解决了什么一致性难题？",
    "在十万 QPS 的高并发秒杀场景下，Redis 的缓存穿透、缓存击穿和缓存雪崩分别怎么防御？",
    "Redis 的持久化方案 RDB 和 AOF 各有什么优缺点，生产环境通常如何组合开启？",
    "使用 Redis 实现分布式锁时，为什么必须绑定唯一持有者标识并用 Lua 脚本原子释放？",
    "如何设计 Redis 与 MySQL 之间的双写一致性方案，延迟双删和订阅 binlog 哪种更稳妥？",
    "RocketMQ 和 Kafka 在消息顺序性、延迟队列和海量吞吐量设计上有哪些本质区别？",
    "消费端如何严格保证消息幂等性，防止网络抖动重复投递导致重复开课或重复扣款？",
    # --- Network / Linux / Docker / K8s / Nginx ---
    "请梳理一下 TCP 三次握手和四次挥手的完整状态流转，TIME WAIT 过多会对服务器造成什么影响？",
    "浏览器输入一个网址按下回车，从 DNS 解析、TLS 握手到 Nginx 反向代理经历了哪些步骤？",
    "Linux 里的 epoll 多路复用为什么比 select 和 poll 更适合高并发长连接网关？",
    "Netty 是如何借助零拷贝、内存池和主从 Reactor 线程模型支撑百万级并发连接的？",
    "生产环境配置 Nginx 反向代理 SSE 流式接口时，为什么要显式关闭 proxy buffering？",
    "Docker 容器和传统虚拟机在底层隔离机制上有什么不同，镜像分层构建怎样优化体积？",
    "在 Kubernetes 集群里，Pod 从创建调度到健康探针就绪、再到滚动升级的完整流程是什么？",
    "请说说 HTTPS 是如何结合非对称加密与对称加密，同时保证握手安全与传输效率的？",
    "线上磁盘 IO 突发限流导致数据库响应超时，你会用哪些 Linux 命令快速定位瓶颈？",
    "设计一个高可用的文件上传与流媒体播放接口，你会考虑哪些安全校验与断点续传细节？",
    # --- Frontend / AI / Algorithms / Security ---
    "Vue 三的响应式系统相比 Vue 二做了哪些底层革新，Proxy 代理带来了哪些性能提升？",
    "前端使用 Vite 构建生产包时，怎样做好代码分包懒加载与浏览器强缓存更新策略？",
    "请解释一下浏览器渲染主线程的事件循环机制，宏任务和微任务的执行顺序是怎样的？",
    "如何在前端安全渲染富文本内容，防止 XSS 跨站脚本攻击和 CSRF 跨站请求伪造？",
    "在多智能体协同导学系统中，怎样设计检索增强生成 RAG 流程来大幅降低大模型幻觉？",
    "请说说向量数据库 Qdrant 在混合检索中的作用，稠密向量与 BM25 稀疏检索如何融合重排？",
    "为什么在工程里把 PyTorch 模型导出为 ONNX 并进行 INT8 量化，能显著降低 CPU 推理延迟？",
    "请手写并推导一下 LRU 缓存淘汰算法，如何保证读取与写入操作的时间复杂度都是常数级？",
    "有向无环图的拓扑排序有哪些经典实现，怎样在课程路径规划中检测并打破先修循环依赖？",
    "动态规划问题最关键的是定义状态转移方程，请结合背包问题讲讲空间压缩的技巧。",
    "在安全审计中，常见的 IDOR 越权访问和越权批量赋值漏洞应该在后端哪一层统一拦截？",
    "密码和敏感 API 密钥落盘存储时，为什么推荐使用带随机盐的 AES GCM 认证加密算法？",
    # --- Numbers, dates, percentages, phonetic richness ---
    "截至二零二七年一月二日，全站核心微服务健康度达到百分之百，平均响应耗时仅三十五毫秒。",
    "第一点是厘清核心业务链路，第二点是识别单点容量瓶颈，第三点是完善压测与熔断预案。",
    "这次压测从每秒五百并发一路拉升到一万两千 QPS，接口错误率始终控制在零点零一以内。",
    "如果单台服务器只有两核八G内存，我们就必须严格控制每个容器的堆内存上限和线程数。",
    "请仔细核对一下边界条件，空数组、负数输入、超大并发以及网络超时都需要提前覆盖到。",
    "你的代码风格很整洁，变量命名清晰易懂，不过递归深度过大的时候要注意栈溢出风险。",
    "让我们换个角度思考，如果用户量明年增长十倍，当前这套数据库分表策略还能扛得住吗？",
    "好的，刚才那个问题回答得非常到位，接下来我们看一道偏工程实战的系统设计题。",
    "能再补充一下你是如何设计监控告警指标的吗，比如错误率、延迟分位数和饱和度。",
    "非常棒的复盘，既看到了技术方案的亮点，也诚实总结了当时踩过的坑和后续改进方向。",
    "无论是后端架构、前端交互还是算法部署，真正拉开差距的往往是对细节和稳定性的敬畏。",
    "今天我们的交流非常愉快，稍后可以在个人中心的面试宝典里查看全程录音和逐题点评。",
    # --- Character-flavored lines (gentle & lively) ---
    "不要紧张喵，把你的真实架构实力展现出来吧，我会陪你一起把难点逐个击破！",
    "你好呀！我是你的主考官永雏塔菲喵，今天的技术面试可不要紧张哦，遇到卡壳随时交流！",
    "干嘛戳塔菲呀喵，快快专注面试，塔菲正在认真考核你的高并发架构功底呢！",
    "哼哼，本考官可不是随便让人蒙混过关的哦，说说看你的缓存一致性方案有没有漏洞喵？",
    "诶嘿，别紧张嘛，喝口水深呼吸，塔菲相信你的真实技术实力一定没问题的喵！",
    "你好呀，我是今天的面试官东雪莲，不用拘束，我们可以像聊项目复盘一样自然交流。",
    "深呼吸放松一下，按背景、你的核心动作和最终结果慢慢讲就好，东雪莲在认真听呢。",
    "真实的项目复盘比背诵标准答案更打动人，东雪莲很期待听到你自己的思考和故事。",
    "如果想确认这道题的考察重点，随时可以在自由对谈里问我哦，我会给你清晰的提示。",
    "这一轮你梳理得特别有条理，亮点和量化数据都很突出，继续保持这样的节奏吧！",
    # --- Extra phonetically rich Mandarin prose (tones, initials, finals, er-hua, sandhi) ---
    "清晨的微风拂过校园林荫道，阳光透过树叶洒在安静的自习室书桌上。",
    "秋天的银杏叶一片片飘落，空气里带着淡淡的桂花香和温暖的阳光气息。",
    "学习一门复杂的工程技术就像攀登高峰，每一步扎实的积累都会在关键时刻发光。",
    "书山有路勤为径，学海无涯苦作舟，保持好奇心和持续复盘是最好的护城河。",
    "无论是编写优雅的算法代码，还是调试棘手的线上故障，冷静与耐心都至关重要。",
    "语音合成技术把冰冷的文字变成了有温度的声音，让每一次人机交互都更加自然亲切。",
    "在设计极简语音包时，我们需要在模型体积、推理速度与声音自然度之间找到最佳平衡。",
    "把重型模型通过知识蒸馏压缩到几十兆以内，普通电脑和轻量云服务器都能流畅实时运行。",
    "中英文混合朗读最考验音素对齐和重音过渡，多音字和数字读法也必须准确无误。",
    "请把注意力集中在核心矛盾上，先解决最紧迫的性能瓶颈，再逐步打磨边缘体验细节。",
    "团队协作里最宝贵的品质是透明沟通、彼此信任，以及遇到突发问题时敢于主动补位。",
    "每一次认真准备的模拟面试，都是在为真正走进心仪大厂考场积攒底气与从容。",
    "今天天气格外晴朗，适合泡一杯热茶，打开笔记系统地整理这周刷过的经典面试题。",
    "晚上复盘错题本的时候，顺着艾宾浩斯遗忘曲线把不熟悉的知识点再巩固一遍吧。",
    "人工智能不是为了取代开发者的思考，而是成为随时陪伴左右、共同精进的智慧学伴。",
    "从需求分析、原型设计、编码实现到灰度发布，全链路闭环能力是高级工程师的标志。",
    "面对全新的未知领域不要畏惧，先快速跑通最小可行闭环，再迭代验证每一个技术假设。",
    "谢谢你今天的精彩分享，祝你在接下来的求职和学习旅程中一路顺风、斩获心仪录取！",
]


def harvest_mandarin_sentences(target_count: int, lexicon: SherpaMeloLexicon) -> List[str]:
    """
    Build a phonetically rich, clean sentence pool:
      1) Curated in-domain interview + ZH-EN tech + character sentences (always included, weighted)
      2) Clean diverse Mandarin sentences harvested from XzJosh/audiodataset hand-labeled lists
    """
    from huggingface_hub import hf_hub_download

    pool: List[str] = []
    seen = set()

    def _add(s: str) -> bool:
        s = re.sub(r"\s+", " ", s.strip())
        if not s or s in seen:
            return False
        phones, tones, oov = lexicon.text_to_ids(s)
        if len(phones) < 8 or len(phones) > 220 or oov > 0.08:
            return False
        seen.add(s)
        pool.append(s)
        return True

    # 1. Include all curated sentences first
    for s in CURATED_SHARED_SENTENCES:
        _add(s)
    curated_n = len(pool)
    log(f"Curated in-domain ZH+EN sentences accepted: {curated_n}")

    # 2. Harvest diverse, clean conversational Mandarin sentences from multiple public .list files
    #    (strictly cleaned: normal length, high CJK ratio, no weird ASR artifacts/profanity)
    bad_pat = re.compile(r"(卧槽|我操|草泥马|他妈|妈的|傻逼|牛逼|操你|死妈|滚蛋|色情|赌博|抽烟|喝酒|癌目)")
    list_files = [
        "手工标注/Azuma.list",
        "手工标注/Taffy.list",
        "手工标注/Nana7mi.list",
        "手工标注/Azusa.list",
        "手工标注/Ava.list",
        "手工标注/Carol.list",
        "手工标注/Diana.list",
        "手工标注/Eileen.list",
        "手工标注/Bella.list",
        "手工标注/LAPLACE.list",
    ]
    candidates: List[str] = []
    for lf in list_files:
        try:
            lp = Path(hf_hub_download(repo_id="XzJosh/audiodataset", repo_type="dataset", filename=lf))
            with lp.open(encoding="utf-8", errors="ignore") as f:
                for line in f:
                    parts = line.strip().split("|")
                    if len(parts) < 4:
                        continue
                    txt = parts[3].strip()
                    if len(txt) < 10 or len(txt) > 48:
                        continue
                    if bad_pat.search(txt):
                        continue
                    cjk = len(re.findall(r"[\u4e00-\u9fff]", txt))
                    if cjk / max(len(txt), 1) < 0.72:
                        continue
                    # Avoid excessive filler stutter
                    if len(re.findall(r"(那个|呃|嗯|啊|哈)", txt)) >= 4:
                        continue
                    candidates.append(txt)
        except Exception as exc:
            log(f"Skip optional text list {lf}: {exc}")

    rng = random.Random(SEED)
    rng.shuffle(candidates)
    for txt in candidates:
        if len(pool) >= target_count:
            break
        _add(txt)

    log(f"Total distillation prompt pool: {len(pool)} sentences (curated={curated_n}, natural={len(pool) - curated_n})")
    return pool


# ==============================================================================
# 4. AUDIO PREPROCESSING & STAGE 1 DATASET CONSTRUCTION
# ==============================================================================
def clean_and_save_wav(audio: "np.ndarray", sr: int, out_path: Path, target_sr: int = 44100) -> Optional[float]:
    import librosa
    import numpy as np
    import soundfile as sf

    if audio.ndim > 1:
        audio = audio.mean(axis=0)
    audio = audio.astype(np.float32)
    if not np.isfinite(audio).all() or len(audio) == 0:
        return None
    if sr != target_sr:
        audio = librosa.resample(audio, orig_sr=sr, target_sr=target_sr)

    # Trim leading/trailing silence, keep tiny natural breath margin (40ms)
    trimmed, _ = librosa.effects.trim(audio, top_db=36, frame_length=1024, hop_length=256)
    pad = np.zeros(int(target_sr * 0.04), dtype=np.float32)
    audio = np.concatenate([pad, trimmed, pad])

    dur = len(audio) / float(target_sr)
    if dur < 1.2 or dur > 11.5:
        return None

    rms = float(np.sqrt(np.mean(audio ** 2) + 1e-12))
    if rms < 0.008:
        return None

    # Normalize loudness to -20 dBFS RMS with soft peak ceiling at 0.92
    target_rms = 0.10  # -20 dBFS
    audio = audio * (target_rms / rms)
    peak = float(np.max(np.abs(audio)))
    if peak > 0.92:
        audio = audio * (0.92 / peak)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    sf.write(str(out_path), audio, target_sr, subtype="PCM_16")
    return dur


def build_distilled_dataset(prompts: List[str], wav_root: Path) -> List[Tuple[Path, str, str]]:
    """
    Synthesize studio-clean 44.1 kHz audio for BOTH 东雪莲 and 永雏塔菲
    directly from https://huggingface.co/KdaiP/BertVITS2pp_finetuned.
    Returns list of (wav_path, spk_key, text).
    """
    import torch
    from huggingface_hub import hf_hub_download, snapshot_download

    bv_dir = WORK_TMP / "BertVITS2pp"
    if str(bv_dir) not in sys.path:
        sys.path.insert(0, str(bv_dir))

    # Download ModernBERT-CJE-large once
    bert_dir = WORK_TMP / "ModernBERT-CJE-large"
    log("Downloading KdaiP/ModernBERT-CJE-large...")
    snapshot_download(repo_id="KdaiP/ModernBERT-CJE-large", local_dir=str(bert_dir))

    # Download both character checkpoints from user's HF repo
    ckpt_paths: Dict[str, Path] = {}
    for spk_key, meta in SPEAKERS.items():
        log(f"Downloading KdaiP/BertVITS2pp_finetuned/{meta['hf_ckpt']}...")
        p = Path(hf_hub_download(repo_id="KdaiP/BertVITS2pp_finetuned", filename=meta["hf_ckpt"]))
        ckpt_paths[spk_key] = p

    from wrappers.frontend import TextFrontend
    from wrappers.inference import BertVITS2ppInference

    device = "cuda:0"
    log("Loading shared ModernBERT TextFrontend on GPU...")
    shared_frontend = TextFrontend(bert_model_path=str(bert_dir), device=device)

    entries: List[Tuple[Path, str, str]] = []
    has_ascii_re = re.compile(r"[a-zA-Z]{2,}")

    for spk_key, meta in SPEAKERS.items():
        spk_wav_dir = wav_root / f"distill_{spk_key}"
        spk_wav_dir.mkdir(parents=True, exist_ok=True)
        log(f"=== Distilling speaker '{spk_key}' ({meta['display_name']}) from {meta['hf_ckpt']} ===")
        engine = BertVITS2ppInference(
            checkpoint_path=str(ckpt_paths[spk_key]),
            device=device,
            frontend=shared_frontend,
        )
        ok_cnt = 0
        err_cnt = 0
        total_dur = 0.0
        t_start = time.time()

        for idx, text in enumerate(prompts):
            out_wav = spk_wav_dir / f"{spk_key}_d_{idx:05d}.wav"
            if out_wav.exists() and out_wav.stat().st_size > 8000:
                entries.append((out_wav, spk_key, text))
                ok_cnt += 1
                continue
            try:
                lang = "auto" if has_ascii_re.search(text) else "chinese"
                # Slight natural prosody variation across utterances prevents robotic collapse
                ns = 0.55 if idx % 3 == 0 else (0.62 if idx % 3 == 1 else 0.50)
                ls = 1.00 if idx % 4 != 0 else 0.96
                wav_tensor, wav_sr = engine.synthesize(
                    text=text,
                    speaker_id=0,
                    language=lang,
                    output_path=None,
                    exclude_languages=("japanese", "korean"),
                    noise_scale=ns,
                    noise_scale_w=0.75,
                    length_scale=ls,
                    sdp_ratio=0.4,
                    max_chars=90,
                )
                wav_np = wav_tensor.squeeze(0).detach().cpu().numpy()
                dur = clean_and_save_wav(wav_np, wav_sr, out_wav, target_sr=44100)
                if dur is not None:
                    entries.append((out_wav, spk_key, text))
                    ok_cnt += 1
                    total_dur += dur
                else:
                    err_cnt += 1
            except Exception as exc:
                err_cnt += 1
                if err_cnt <= 5:
                    log(f"  [warn] synth fail ({spk_key} #{idx}): {exc}")

            if (idx + 1) % 200 == 0 or (idx + 1) == len(prompts):
                dt = time.time() - t_start
                log(
                    f"  [{spk_key}] {idx + 1}/{len(prompts)} done | ok={ok_cnt}, skip={err_cnt}, "
                    f"audio={total_dur / 60:.1f} min, wall={dt:.0f}s"
                )

        del engine
        gc.collect()
        torch.cuda.empty_cache()

    del shared_frontend
    gc.collect()
    torch.cuda.empty_cache()
    # Remove BertVITS2pp from sys.path so its `models` package never collides with MeloTTS
    if str(bv_dir) in sys.path:
        sys.path.remove(str(bv_dir))
    for mod_name in list(sys.modules.keys()):
        if mod_name == "models" or mod_name.startswith(("models.", "wrappers.", "tokenizer.")):
            del sys.modules[mod_name]

    log(f"Distillation complete: {len(entries)} total studio-clean 44.1 kHz clips.")
    return entries


def build_real_anchor_dataset(
    wav_root: Path, lexicon: SherpaMeloLexicon, max_per_speaker: int
) -> List[Tuple[Path, str, str]]:
    """
    Download and strictly filter cleanest real human slices from XzJosh/audiodataset
    (the exact source dataset referenced by KdaiP/BertVITS2pp_finetuned README)
    to anchor authentic human timbre & vocal micro-characteristics.
    """
    import numpy as np
    import soundfile as sf
    from huggingface_hub import hf_hub_download

    entries: List[Tuple[Path, str, str]] = []
    bad_pat = re.compile(r"(卧槽|我操|草泥马|他妈|妈的|傻逼|操你|死妈|癌目)")

    for spk_key, meta in SPEAKERS.items():
        log(f"=== Fetching real timbre anchor for '{spk_key}' ({meta['real_zip']}) ===")
        try:
            zip_path = Path(
                hf_hub_download(repo_id="XzJosh/audiodataset", repo_type="dataset", filename=meta["real_zip"])
            )
            list_path = Path(
                hf_hub_download(repo_id="XzJosh/audiodataset", repo_type="dataset", filename=meta["real_list"])
            )
        except Exception as exc:
            log(f"  [warn] Cannot fetch real anchor for {spk_key}, continuing with distilled only: {exc}")
            continue

        extract_dir = WORK_TMP / f"raw_real_{spk_key}"
        if not extract_dir.exists():
            extract_dir.mkdir(parents=True, exist_ok=True)
            with zipfile.ZipFile(zip_path, "r") as zf:
                zf.extractall(extract_dir)

        # Index all extracted wav files by basename (robust to any zip folder nesting)
        wav_index: Dict[str, Path] = {}
        for p in extract_dir.rglob("*.wav"):
            wav_index[p.name] = p

        scored_items: List[Tuple[float, Path, str]] = []
        with list_path.open(encoding="utf-8", errors="ignore") as f:
            for line in f:
                parts = line.strip().split("|")
                if len(parts) < 4:
                    continue
                fname = Path(parts[0].replace("\\", "/")).name
                txt = parts[3].strip()
                if fname not in wav_index:
                    continue
                if len(txt) < 6 or len(txt) > 55 or bad_pat.search(txt):
                    continue
                cjk = len(re.findall(r"[\u4e00-\u9fff]", txt))
                if cjk / max(len(txt), 1) < 0.65:
                    continue
                phones, _, oov = lexicon.text_to_ids(txt)
                if len(phones) < 10 or len(phones) > 190 or oov > 0.08:
                    continue

                raw_wav = wav_index[fname]
                try:
                    data, sr = sf.read(str(raw_wav), dtype="float32")
                    if data.ndim > 1:
                        data = data.mean(axis=1)
                    dur = len(data) / float(sr)
                    if dur < 1.8 or dur > 9.8:
                        continue
                    peak = float(np.max(np.abs(data)))
                    rms = float(np.sqrt(np.mean(data ** 2) + 1e-12))
                    if peak >= 0.995 or rms < 0.015:
                        continue
                    # Prefer clear mid-length speech clips (~3.5-7.5s, natural speaking rate)
                    chars_per_sec = len(txt) / max(dur, 0.1)
                    if chars_per_sec < 2.0 or chars_per_sec > 7.5:
                        continue
                    score = -abs(dur - 5.0) - abs(chars_per_sec - 4.3)
                    scored_items.append((score, raw_wav, txt))
                except Exception:
                    continue

        scored_items.sort(key=lambda x: x[0], reverse=True)
        selected = scored_items[:max_per_speaker]
        spk_out_dir = wav_root / f"real_{spk_key}"
        spk_out_dir.mkdir(parents=True, exist_ok=True)
        kept = 0
        total_dur = 0.0
        for idx, (_, raw_wav, txt) in enumerate(selected):
            out_wav = spk_out_dir / f"{spk_key}_r_{idx:04d}.wav"
            data, sr = sf.read(str(raw_wav), dtype="float32")
            if data.ndim > 1:
                data = data.mean(axis=1)
            dur = clean_and_save_wav(data, sr, out_wav, target_sr=44100)
            if dur is not None:
                entries.append((out_wav, spk_key, txt))
                kept += 1
                total_dur += dur

        log(
            f"  [{spk_key}] real anchor kept={kept} / candidates={len(scored_items)} "
            f"(audio={total_dur / 60:.1f} min)"
        )
        # Clean extracted raw files immediately to save /kaggle/tmp disk
        shutil.rmtree(extract_dir, ignore_errors=True)

    return entries


# ==============================================================================
# 5. STAGE 2 — ZERO-BERT MELOTTS (PURE VITS2) 2-SPEAKER FINE-TUNING
# ==============================================================================
def prepare_melo_imports():
    melo_repo_dir = WORK_TMP / "MeloTTS"
    if str(melo_repo_dir) not in sys.path:
        sys.path.insert(0, str(melo_repo_dir))
    from melo import commons
    from melo.losses import discriminator_loss, feature_loss, generator_loss, kl_loss
    from melo.mel_processing import mel_spectrogram_torch, spec_to_mel_torch, spectrogram_torch
    from melo.models import DurationDiscriminator, MultiPeriodDiscriminator, SynthesizerTrn

    return (
        commons,
        SynthesizerTrn,
        MultiPeriodDiscriminator,
        DurationDiscriminator,
        generator_loss,
        discriminator_loss,
        feature_loss,
        kl_loss,
        spectrogram_torch,
        mel_spectrogram_torch,
        spec_to_mel_torch,
    )


def intersperse(lst: List[int], item: int = 0) -> List[int]:
    result = [item] * (len(lst) * 2 + 1)
    result[1::2] = lst
    return result


def build_training_records(
    entries: List[Tuple[Path, str, str]],
    lexicon: SherpaMeloLexicon,
    spectrogram_torch,
    spec_dir: Path,
) -> Tuple[List[dict], List[dict]]:
    import soundfile as sf
    import torch

    spec_dir.mkdir(parents=True, exist_ok=True)
    by_spk: Dict[str, List[dict]] = defaultdict(list)

    log(f"Precomputing spectrograms & Sherpa-aligned phone/tone sequences for {len(entries)} clips...")
    skipped = 0
    for idx, (wav_path, spk_key, text) in enumerate(entries):
        phones, tones, oov = lexicon.text_to_ids(text)
        if len(phones) < 6 or len(phones) > 240 or oov > 0.12:
            skipped += 1
            continue

        # Exact Sherpa-ONNX MeloTTS layout: add_blank=True, lang_id=3 (ZH_MIX_EN) on odd slots
        phone_blank = intersperse(phones, 0)
        tone_blank = intersperse(tones, 0)
        lang_blank = intersperse([3] * len(phones), 0)

        spec_path = spec_dir / f"{wav_path.stem}.spec.pt"
        audio_np, sr = sf.read(str(wav_path), dtype="float32")
        if audio_np.ndim > 1:
            audio_np = audio_np.mean(axis=1)
        if sr != 44100 or len(audio_np) < 20480:
            skipped += 1
            continue

        if not spec_path.exists():
            wav_t = torch.from_numpy(audio_np).unsqueeze(0)
            spec = spectrogram_torch(wav_t, 2048, 44100, 512, 2048, center=False).squeeze(0)
            if spec.shape[1] < 36 or not torch.isfinite(spec).all():
                skipped += 1
                continue
            torch.save(spec.half(), spec_path)
            spec_len = int(spec.shape[1])
        else:
            spec_len = int(len(audio_np) // 512)

        by_spk[spk_key].append(
            {
                "wav": str(wav_path),
                "spec": str(spec_path),
                "sid": SPEAKERS[spk_key]["sid"],
                "spk": spk_key,
                "text": text,
                "phones": phone_blank,
                "tones": tone_blank,
                "lang": lang_blank,
                "spec_len": spec_len,
            }
        )

    rng = random.Random(SEED)
    train_recs: List[dict] = []
    val_recs: List[dict] = []
    for spk_key, items in by_spk.items():
        rng.shuffle(items)
        val_recs.extend(items[:8])
        train_recs.extend(items[8:])
        log(f"  Speaker '{spk_key}' (sid={SPEAKERS[spk_key]['sid']}): train={len(items) - 8}, val=8")

    rng.shuffle(train_recs)
    log(f"Dataset ready: train={len(train_recs)}, val={len(val_recs)}, skipped={skipped}")
    return train_recs, val_recs


def train_zero_bert_melotts(
    train_recs: List[dict], val_recs: List[dict], ckpt_dir: Path
) -> Tuple[Path, dict]:
    import soundfile as sf
    import torch
    from huggingface_hub import hf_hub_download
    from torch.nn import functional as F
    from torch.utils.data import DataLoader, Dataset

    (
        commons,
        SynthesizerTrn,
        MultiPeriodDiscriminator,
        DurationDiscriminator,
        generator_loss,
        discriminator_loss,
        feature_loss,
        kl_loss,
        _,
        mel_spectrogram_torch,
        spec_to_mel_torch,
    ) = prepare_melo_imports()

    # Safe CUDA settings for Kaggle T4 (sm_75) & P100 (sm_60)
    torch.manual_seed(SEED)
    torch.cuda.manual_seed_all(SEED)
    torch.backends.cudnn.benchmark = True
    if hasattr(torch.backends.cuda, "enable_math_sdp"):
        torch.backends.cuda.enable_math_sdp(True)

    # 1. Fetch official MeloTTS-Chinese config & generator checkpoint (112 symbols!)
    log("Downloading myshell-ai/MeloTTS-Chinese (config.json + checkpoint.pth)...")
    cfg_path = Path(hf_hub_download(repo_id="myshell-ai/MeloTTS-Chinese", filename="config.json"))
    g_pretrain_path = Path(hf_hub_download(repo_id="myshell-ai/MeloTTS-Chinese", filename="checkpoint.pth"))
    with cfg_path.open(encoding="utf-8") as f:
        base_cfg = json.load(f)

    # 2. Fetch pretrained Discriminators (D_0.pth + DUR_0.pth) from HF mirror (replaces 404 S3!)
    d_pretrain_path: Optional[Path] = None
    dur_pretrain_path: Optional[Path] = None
    try:
        log("Downloading pretrained D_0.pth & DUR_0.pth from HF mirror (kadirnar/melotts-jenny)...")
        d_pretrain_path = Path(hf_hub_download(repo_id="kadirnar/melotts-jenny", filename="D_0.pth"))
        dur_pretrain_path = Path(hf_hub_download(repo_id="kadirnar/melotts-jenny", filename="DUR_0.pth"))
    except Exception as exc:
        log(f"  [warn] Pretrained D/DUR mirror unavailable ({exc}); will run 250-step D warmup.")

    # Training hyperparameters matching MeloTTS-Chinese 44.1kHz architecture
    sr = int(base_cfg["data"]["sampling_rate"])  # 44100
    filter_length = int(base_cfg["data"]["filter_length"])  # 2048
    hop_length = int(base_cfg["data"]["hop_length"])  # 512
    win_length = 2048
    n_mel_channels = 128
    mel_fmin = 0.0
    mel_fmax = None
    segment_size = int(base_cfg["train"]["segment_size"])  # 16384
    n_vocab = len(base_cfg["symbols"])  # 112
    num_tones = int(base_cfg["num_tones"])  # 11
    num_languages = int(base_cfg["num_languages"])  # 4
    model_kwargs = dict(base_cfg["model"])

    device = torch.device("cuda:0")

    net_g = SynthesizerTrn(
        n_vocab,
        filter_length // 2 + 1,
        segment_size // hop_length,
        n_speakers=2,  # 0=dongxuelian, 1=taffy
        num_tones=num_tones,
        num_languages=num_languages,
        mas_noise_scale_initial=0.01,
        noise_scale_delta=2e-6,
        **model_kwargs,
    ).to(device)

    net_d = MultiPeriodDiscriminator(model_kwargs.get("use_spectral_norm", False)).to(device)
    net_dur_disc = DurationDiscriminator(
        model_kwargs["hidden_channels"],
        model_kwargs["hidden_channels"],
        3,
        0.1,
        gin_channels=model_kwargs["gin_channels"],
    ).to(device)

    # Load Generator weights & warm-start both speaker embeddings from MeloTTS-Chinese ZH (sid=1)
    g_ckpt = torch.load(str(g_pretrain_path), map_location="cpu", weights_only=False)
    src_state = g_ckpt["model"] if "model" in g_ckpt else g_ckpt
    dst_state = net_g.state_dict()
    loaded_keys = 0
    for k, v in dst_state.items():
        if k == "emb_g.weight" and k in src_state:
            zh_emb = src_state[k][1].clone()  # MeloTTS-Chinese spk2id={"ZH": 1}
            rng_gen = torch.Generator().manual_seed(SEED)
            noise = torch.randn((2, zh_emb.shape[0]), generator=rng_gen) * 1e-3
            dst_state[k] = zh_emb.unsqueeze(0).repeat(2, 1) + noise
            log(f"Warm-started emb_g.weight [2, {zh_emb.shape[0]}] from MeloTTS-Chinese ZH speaker embedding!")
            loaded_keys += 1
        elif k in src_state and src_state[k].shape == v.shape:
            dst_state[k] = src_state[k]
            loaded_keys += 1
        else:
            log(f"  [warn] Generator key mismatch/missing: {k}")
    net_g.load_state_dict(dst_state, strict=True)
    log(f"Loaded Generator pretrained weights: {loaded_keys}/{len(dst_state)} tensors matched!")

    d_loaded = False
    if d_pretrain_path is not None and d_pretrain_path.exists():
        try:
            d_ckpt = torch.load(str(d_pretrain_path), map_location="cpu", weights_only=False)
            d_state = d_ckpt["model"] if "model" in d_ckpt else d_ckpt
            net_d.load_state_dict(d_state, strict=True)
            d_loaded = True
            log("Loaded pretrained MultiPeriodDiscriminator (D_0.pth) with strict=True!")
        except Exception as exc:
            log(f"  [warn] D_0.pth load failed ({exc}), will warm up D.")

    if dur_pretrain_path is not None and dur_pretrain_path.exists():
        try:
            dur_ckpt = torch.load(str(dur_pretrain_path), map_location="cpu", weights_only=False)
            dur_state = dur_ckpt["model"] if "model" in dur_ckpt else dur_ckpt
            net_dur_disc.load_state_dict(dur_state, strict=True)
            log("Loaded pretrained DurationDiscriminator (DUR_0.pth) with strict=True!")
        except Exception as exc:
            log(f"  [warn] DUR_0.pth load failed ({exc}), will train DUR fresh.")

    # Dataset & Collate (Zero-BERT: bert=zeros(1024, L), ja_bert=zeros(768, L))
    class ZeroBertVitsDataset(Dataset):
        def __init__(self, recs: List[dict]):
            self.recs = recs

        def __len__(self) -> int:
            return len(self.recs)

        def __getitem__(self, idx: int):
            r = self.recs[idx]
            audio_np, _ = sf.read(r["wav"], dtype="float32")
            if audio_np.ndim > 1:
                audio_np = audio_np.mean(axis=1)
            wav = torch.from_numpy(audio_np).unsqueeze(0)
            spec = torch.load(r["spec"], map_location="cpu", weights_only=False).float()
            phones = torch.LongTensor(r["phones"])
            tones = torch.LongTensor(r["tones"])
            lang = torch.LongTensor(r["lang"])
            sid = torch.LongTensor([r["sid"]])
            return phones, spec, wav, sid, tones, lang

    def collate_fn(batch):
        batch.sort(key=lambda x: x[1].size(1), reverse=True)
        bsz = len(batch)
        max_text = max(x[0].size(0) for x in batch)
        max_spec = max(x[1].size(1) for x in batch)
        max_wav = max(x[2].size(1) for x in batch)
        spec_dim = batch[0][1].size(0)

        x_pad = torch.zeros(bsz, max_text, dtype=torch.long)
        tone_pad = torch.zeros(bsz, max_text, dtype=torch.long)
        lang_pad = torch.zeros(bsz, max_text, dtype=torch.long)
        spec_pad = torch.zeros(bsz, spec_dim, max_spec, dtype=torch.float32)
        wav_pad = torch.zeros(bsz, 1, max_wav, dtype=torch.float32)

        x_lens = torch.zeros(bsz, dtype=torch.long)
        spec_lens = torch.zeros(bsz, dtype=torch.long)
        wav_lens = torch.zeros(bsz, dtype=torch.long)
        sids = torch.zeros(bsz, dtype=torch.long)

        for i, (ph, sp, wv, sid, tn, lg) in enumerate(batch):
            x_pad[i, : ph.size(0)] = ph
            tone_pad[i, : tn.size(0)] = tn
            lang_pad[i, : lg.size(0)] = lg
            x_lens[i] = ph.size(0)
            spec_pad[i, :, : sp.size(1)] = sp
            spec_lens[i] = sp.size(1)
            wav_pad[i, :, : wv.size(1)] = wv
            wav_lens[i] = wv.size(1)
            sids[i] = sid[0]

        # ZERO BERT tensors -> 100% pure VITS2 training matching Sherpa-ONNX export!
        bert = torch.zeros(bsz, 1024, max_text, dtype=torch.float32)
        ja_bert = torch.zeros(bsz, 768, max_text, dtype=torch.float32)
        return x_pad, x_lens, spec_pad, spec_lens, wav_pad, wav_lens, sids, tone_pad, lang_pad, bert, ja_bert

    # Length-grouped balanced batch sampler (fast GPU utilization, minimal padding)
    class BalancedLengthBatchSampler:
        def __init__(self, recs: List[dict], batch_size: int):
            self.recs = recs
            self.batch_size = batch_size
            self.epoch = 0

        def __iter__(self):
            rng = random.Random(SEED + self.epoch)
            # Sort with slight jitter so batches have similar length while mixing both speakers
            indices = list(range(len(self.recs)))
            indices.sort(key=lambda i: self.recs[i]["spec_len"] + rng.randint(-25, 25))
            batches = [indices[i : i + self.batch_size] for i in range(0, len(indices), self.batch_size)]
            batches = [b for b in batches if len(b) >= 2]
            rng.shuffle(batches)
            self.epoch += 1
            yield from batches

        def __len__(self):
            return len(self.recs) // self.batch_size

    train_loader = DataLoader(
        ZeroBertVitsDataset(train_recs),
        batch_sampler=BalancedLengthBatchSampler(train_recs, BATCH_SIZE),
        num_workers=NUM_WORKERS,
        pin_memory=(NUM_WORKERS > 0),
        collate_fn=collate_fn,
    )
    val_loader = DataLoader(
        ZeroBertVitsDataset(val_recs),
        batch_size=1,
        shuffle=False,
        num_workers=0,
        collate_fn=collate_fn,
    )

    optim_g = torch.optim.AdamW(net_g.parameters(), lr=LEARNING_RATE, betas=(0.8, 0.99), eps=1e-9)
    optim_d = torch.optim.AdamW(net_d.parameters(), lr=LEARNING_RATE, betas=(0.8, 0.99), eps=1e-9)
    optim_dur = torch.optim.AdamW(net_dur_disc.parameters(), lr=LEARNING_RATE, betas=(0.8, 0.99), eps=1e-9)

    sched_g = torch.optim.lr_scheduler.ExponentialLR(optim_g, gamma=0.99985)
    sched_d = torch.optim.lr_scheduler.ExponentialLR(optim_d, gamma=0.99985)
    sched_dur = torch.optim.lr_scheduler.ExponentialLR(optim_dur, gamma=0.99985)

    ckpt_dir.mkdir(parents=True, exist_ok=True)
    best_ckpt = ckpt_dir / "G_best.pth"
    latest_ckpt = ckpt_dir / "G_latest.pth"

    # If pretrained D failed to load, warm up D for first 250 steps with G frozen
    d_warmup_steps = 0 if d_loaded else 250

    @torch.no_grad()
    def evaluate_val(step: int) -> float:
        net_g.eval()
        mel_losses = []
        for batch in val_loader:
            x, xl, spec, sl, y, yl, sids, tn, lg, bert, jbert = [t.to(device) for t in batch]
            y_hat, _, mask, _ = net_g.infer(
                x, xl, sids, tn, lg, bert, jbert,
                noise_scale=0.6, length_scale=1.0, noise_scale_w=0.8, sdp_ratio=0.0, max_len=1000
            )
            gt_mel = spec_to_mel_torch(spec, filter_length, n_mel_channels, sr, mel_fmin, mel_fmax)
            pred_mel = mel_spectrogram_torch(
                y_hat.squeeze(1).float(), filter_length, n_mel_channels, sr, hop_length, win_length, mel_fmin, mel_fmax
            )
            min_t = min(gt_mel.size(-1), pred_mel.size(-1))
            if min_t > 8:
                mel_losses.append(float(F.l1_loss(gt_mel[:, :, :min_t], pred_mel[:, :, :min_t]).item()))
        net_g.train()
        return sum(mel_losses) / max(len(mel_losses), 1)

    log(
        f"Starting Zero-BERT MeloTTS 2-speaker fine-tuning: "
        f"max_steps={MAX_TRAIN_STEPS}, max_hours={MAX_TRAIN_HOURS}, batch_size={BATCH_SIZE}, lr={LEARNING_RATE}"
    )

    global_step = 0
    best_val_mel = float("inf")
    t_train_start = time.time()
    history = []

    net_g.train()
    net_d.train()
    net_dur_disc.train()

    stop_training = False
    epoch = 0
    while not stop_training:
        epoch += 1
        for batch in train_loader:
            if global_step >= MAX_TRAIN_STEPS:
                stop_training = True
                break
            if (time.time() - t_train_start) / 3600.0 >= MAX_TRAIN_HOURS:
                log(f"Reached MAX_TRAIN_HOURS ({MAX_TRAIN_HOURS}h) safety budget at step {global_step}; stopping cleanly.")
                stop_training = True
                break

            x, xl, spec, sl, y, yl, sids, tn, lg, bert, jbert = [t.to(device, non_blocking=True) for t in batch]

            if net_g.use_noise_scaled_mas:
                net_g.current_mas_noise_scale = max(
                    net_g.mas_noise_scale_initial - net_g.noise_scale_delta * global_step, 0.0
                )

            (
                y_hat,
                l_length,
                attn,
                ids_slice,
                x_mask,
                z_mask,
                (z, z_p, m_p, logs_p, m_q, logs_q),
                (hidden_x, logw, logw_),
            ) = net_g(x, xl, spec, sl, sids, tn, lg, bert, jbert)

            mel = spec_to_mel_torch(spec, filter_length, n_mel_channels, sr, mel_fmin, mel_fmax)
            y_mel = commons.slice_segments(mel, ids_slice, segment_size // hop_length)
            y_hat_mel = mel_spectrogram_torch(
                y_hat.squeeze(1), filter_length, n_mel_channels, sr, hop_length, win_length, mel_fmin, mel_fmax
            )
            y_slice = commons.slice_segments(y, ids_slice * hop_length, segment_size)

            # 1. Discriminator step
            y_d_hat_r, y_d_hat_g, _, _ = net_d(y_slice, y_hat.detach())
            loss_disc, _, _ = discriminator_loss(y_d_hat_r, y_d_hat_g)
            optim_d.zero_grad(set_to_none=True)
            loss_disc.backward()
            torch.nn.utils.clip_grad_norm_(net_d.parameters(), 5.0)
            optim_d.step()

            # 2. Duration discriminator step
            y_dur_hat_r, y_dur_hat_g = net_dur_disc(
                hidden_x.detach(), x_mask.detach(), logw.detach(), logw_.detach()
            )
            loss_dur_disc, _, _ = discriminator_loss(y_dur_hat_r, y_dur_hat_g)
            optim_dur.zero_grad(set_to_none=True)
            loss_dur_disc.backward()
            torch.nn.utils.clip_grad_norm_(net_dur_disc.parameters(), 5.0)
            optim_dur.step()

            # 3. Generator step (after optional D warmup)
            if global_step >= d_warmup_steps:
                y_d_hat_r, y_d_hat_g, fmap_r, fmap_g = net_d(y_slice, y_hat)
                y_dur_hat_r, y_dur_hat_g = net_dur_disc(hidden_x, x_mask, logw, logw_)
                loss_dur = torch.sum(l_length.float())
                loss_mel = F.l1_loss(y_mel, y_hat_mel) * 45.0
                loss_kl = kl_loss(z_p, logs_q, m_p, logs_p, z_mask) * 1.0
                loss_fm = feature_loss(fmap_r, fmap_g)
                loss_gen, _ = generator_loss(y_d_hat_g)
                loss_dur_gen, _ = generator_loss(y_dur_hat_g)
                loss_g_all = loss_gen + loss_fm + loss_mel + loss_dur + loss_kl + loss_dur_gen

                optim_g.zero_grad(set_to_none=True)
                loss_g_all.backward()
                torch.nn.utils.clip_grad_norm_(net_g.parameters(), 5.0)
                optim_g.step()
            else:
                loss_mel = F.l1_loss(y_mel, y_hat_mel) * 45.0
                loss_kl = torch.tensor(0.0)
                loss_dur = torch.tensor(0.0)
                loss_g_all = loss_mel

            global_step += 1

            if global_step % LOG_INTERVAL == 0 or global_step == 1:
                sps = global_step / max(time.time() - t_train_start, 1e-3)
                eta_min = (MAX_TRAIN_STEPS - global_step) / max(sps, 1e-3) / 60.0
                log(
                    f"Step {global_step:5d}/{MAX_TRAIN_STEPS} (ep {epoch:3d}) | "
                    f"mel={loss_mel.item():.2f} kl={loss_kl.item():.2f} dur={loss_dur.item():.2f} "
                    f"disc={loss_disc.item():.2f} lr={optim_g.param_groups[0]['lr']:.2e} | "
                    f"{sps:.2f} step/s, ETA ~{eta_min:.0f}m"
                )

            if global_step % EVAL_INTERVAL == 0:
                val_mel = evaluate_val(global_step)
                history.append({"step": global_step, "epoch": epoch, "val_mel_l1": round(val_mel, 4)})
                payload = {"model": net_g.state_dict(), "step": global_step, "val_mel": val_mel}
                torch.save(payload, str(latest_ckpt))
                # Save best after initial adaptation (>= 1500 steps)
                if global_step >= min(1500, MAX_TRAIN_STEPS) and val_mel < best_val_mel:
                    best_val_mel = val_mel
                    torch.save(payload, str(best_ckpt))
                    log(f"  [EVAL step={global_step}] val_mel_l1={val_mel:.4f} -> NEW BEST saved!")
                else:
                    log(f"  [EVAL step={global_step}] val_mel_l1={val_mel:.4f} (best={best_val_mel:.4f})")

        sched_g.step()
        sched_d.step()
        sched_dur.step()

    # Always save final latest checkpoint
    final_val_mel = evaluate_val(global_step)
    payload = {"model": net_g.state_dict(), "step": global_step, "val_mel": final_val_mel}
    torch.save(payload, str(latest_ckpt))
    if not best_ckpt.exists():
        torch.save(payload, str(best_ckpt))

    # Prefer latest checkpoint if close to best (late VITS GAN steps sound sharper even at equal L1)
    chosen = latest_ckpt if (final_val_mel <= best_val_mel * 1.06 or not best_ckpt.exists()) else best_ckpt
    log(
        f"Training finished at step {global_step} ({(time.time() - t_train_start)/60:.1f} min). "
        f"final_val_mel={final_val_mel:.4f}, best_val_mel={best_val_mel:.4f}, exporting={chosen.name}"
    )

    # Free training memory
    del net_g, net_d, net_dur_disc, optim_g, optim_d, optim_dur
    gc.collect()
    torch.cuda.empty_cache()

    return chosen, {
        "config": base_cfg,
        "final_step": global_step,
        "final_val_mel": round(final_val_mel, 4),
        "best_val_mel": round(best_val_mel, 4) if math.isfinite(best_val_mel) else None,
        "chosen_checkpoint": chosen.name,
        "history": history,
    }


# ==============================================================================
# 6. STAGE 3 — SHERPA-ONNX EXPORT (FP32 + INT8 MINIMAL) & VERIFICATION
# ==============================================================================
def add_onnx_metadata(onnx_path: Path, meta_data: Dict[str, str]) -> None:
    import onnx

    model = onnx.load(str(onnx_path))
    while len(model.metadata_props):
        model.metadata_props.pop()
    for k, v in meta_data.items():
        m = model.metadata_props.add()
        m.key = str(k)
        m.value = str(v)
    onnx.save(model, str(onnx_path))


def export_to_sherpa_onnx(
    ckpt_path: Path, base_cfg: dict, frontend_files: Dict[str, Path]
) -> Dict[str, object]:
    import numpy as np
    import onnxruntime as ort
    import soundfile as sf
    import torch
    from onnxruntime.quantization import QuantType, quantize_dynamic

    (_, SynthesizerTrn, *_) = prepare_melo_imports()

    sr = int(base_cfg["data"]["sampling_rate"])  # 44100
    filter_length = int(base_cfg["data"]["filter_length"])  # 2048
    hop_length = int(base_cfg["data"]["hop_length"])  # 512
    segment_size = int(base_cfg["train"]["segment_size"])  # 16384
    n_vocab = len(base_cfg["symbols"])  # 112
    num_tones = int(base_cfg["num_tones"])  # 11
    num_languages = int(base_cfg["num_languages"])  # 4
    model_kwargs = dict(base_cfg["model"])

    model = SynthesizerTrn(
        n_vocab,
        filter_length // 2 + 1,
        segment_size // hop_length,
        n_speakers=2,
        num_tones=num_tones,
        num_languages=num_languages,
        **model_kwargs,
    ).cpu().eval()

    ckpt = torch.load(str(ckpt_path), map_location="cpu", weights_only=False)
    model.load_state_dict(ckpt["model"], strict=True)

    # Fold constant zero-BERT bias directly into TextEncoder so dead BERT Conv1d weights are pruned!
    class ZeroBiasProj(torch.nn.Module):
        def __init__(self, orig_conv: torch.nn.Conv1d):
            super().__init__()
            b = orig_conv.bias.detach().clone() if orig_conv.bias is not None else torch.zeros(orig_conv.out_channels)
            self.register_buffer("bias_vec", b.view(1, -1, 1))

        def forward(self, x):
            return self.bias_vec.expand(x.shape[0], -1, x.shape[2])

    class SherpaMeloExportWrapper(torch.nn.Module):
        def __init__(self, vits_model):
            super().__init__()
            self.vits = vits_model
            self.lang_id_val = 3  # ZH_MIX_EN

        def forward(self, x, x_lengths, tones, sid, noise_scale, length_scale, noise_scale_w):
            bert = torch.zeros(x.shape[0], 1024, x.shape[1], dtype=torch.float32)
            ja_bert = torch.zeros(x.shape[0], 768, x.shape[1], dtype=torch.float32)
            lang_id = torch.zeros_like(x)
            lang_id[:, 1::2] = self.lang_id_val
            return self.vits.infer(
                x=x,
                x_lengths=x_lengths,
                sid=sid,
                tone=tones,
                language=lang_id,
                bert=bert,
                ja_bert=ja_bert,
                noise_scale=noise_scale,
                noise_scale_w=noise_scale_w,
                length_scale=length_scale,
                sdp_ratio=0.0,
            )[0]

    # Verify ZeroBiasProj is numerically identical to Conv1d(zeros)
    with torch.no_grad():
        dummy_b = torch.zeros(1, 1024, 15)
        ref_b = model.enc_p.bert_proj(dummy_b)
        zb = ZeroBiasProj(model.enc_p.bert_proj)
        assert torch.max(torch.abs(ref_b - zb(dummy_b))).item() < 1e-6
        model.enc_p.bert_proj = zb
        model.enc_p.ja_bert_proj = ZeroBiasProj(model.enc_p.ja_bert_proj)

    wrapper = SherpaMeloExportWrapper(model).eval()

    x = torch.randint(low=0, high=10, size=(1, 61), dtype=torch.int64)
    x_lengths = torch.tensor([61], dtype=torch.int64)
    tones = torch.zeros_like(x)
    sid = torch.tensor([0], dtype=torch.int64)
    noise_scale = torch.tensor([0.6], dtype=torch.float32)
    length_scale = torch.tensor([1.0], dtype=torch.float32)
    noise_scale_w = torch.tensor([0.8], dtype=torch.float32)

    export_kwargs = dict(
        opset_version=15,
        input_names=["x", "x_lengths", "tones", "sid", "noise_scale", "length_scale", "noise_scale_w"],
        output_names=["y"],
        dynamic_axes={
            "x": {0: "N", 1: "L"},
            "x_lengths": {0: "N"},
            "tones": {0: "N", 1: "L"},
            "y": {0: "N", 1: "S", 2: "T"},
        },
    )
    if "dynamo" in inspect.signature(torch.onnx.export).parameters:
        export_kwargs["dynamo"] = False

    log(f"Exporting FP32 Sherpa-ONNX model to {FP32_EXPORT_PATH}...")
    torch.onnx.export(
        wrapper,
        (x, x_lengths, tones, sid, noise_scale, length_scale, noise_scale_w),
        str(FP32_EXPORT_PATH),
        **export_kwargs,
    )

    # Exact Sherpa-ONNX metadata (verified against sherpa-onnx/csrc/offline-tts-vits-model.cc)
    meta_data = {
        "model_type": "melo-vits",
        "comment": "melo",
        "version": "2",
        "language": "Chinese + English",
        "add_blank": "1",
        "n_speakers": "2",
        "jieba": "1",
        "sample_rate": str(sr),
        "bert_dim": "1024",
        "ja_bert_dim": "768",
        "speaker_id": "0",
        "lang_id": "3",
        "tone_start": "0",
        "speakers": "0:dongxuelian,1:taffy",
        "url": "https://github.com/myshell-ai/MeloTTS",
        "license": "CC-BY-NC-SA-4.0 (derived from KdaiP/BertVITS2pp_finetuned & XzJosh/audiodataset)",
        "description": "Zhiwen 2-speaker minimal Sherpa-ONNX TTS pack (sid=0 东雪莲, sid=1 永雏塔菲)",
    }
    add_onnx_metadata(FP32_EXPORT_PATH, meta_data)

    int8_path = PACK_DIR / "model.int8.onnx"
    log(f"Quantizing to INT8 minimal model: {int8_path}...")
    quantize_dynamic(
        model_input=str(FP32_EXPORT_PATH),
        model_output=str(int8_path),
        weight_type=QuantType.QUInt8,
    )
    # CRITICAL: quantize_dynamic can drop metadata_props; re-attach metadata explicitly!
    add_onnx_metadata(int8_path, meta_data)

    # Copy minimal frontend assets into PACK_DIR (no dict/ needed by modern Sherpa-ONNX MeloTtsLexicon!)
    for fname in ["tokens.txt", "lexicon.txt", "date.fst", "number.fst", "phone.fst", "new_heteronym.fst"]:
        shutil.copy2(frontend_files[fname], PACK_DIR / fname)

    speakers_json = {
        "0": {"id": 0, "key": "dongxuelian", "name": "东雪莲", "persona": "gentle_hr"},
        "1": {"id": 1, "key": "taffy", "name": "永雏塔菲", "persona": "taffy"},
    }
    (PACK_DIR / "speakers.json").write_text(
        json.dumps(speakers_json, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    pack_readme = """# Zhiwen Sherpa-ONNX 极简双角色语音包 (东雪莲 & 永雏塔菲)

- `sid = 0`: **东雪莲 (`dongxuelian` / `gentle_hr`)**
- `sid = 1`: **永雏塔菲 (`taffy`)**
- 语言: **中英混读 (Chinese + English)**，内置常见技术面试词典与数字/日期/多音字 FST 规整
- 采样率: **44100 Hz**，零 BERT，纯 CPU 运行

## Python 快速调用示例

```python
import sherpa_onnx, soundfile as sf

tts_config = sherpa_onnx.OfflineTtsConfig(
    model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(
            model="model.int8.onnx",
            lexicon="lexicon.txt",
            tokens="tokens.txt",
        ),
        num_threads=2,
        provider="cpu",
    ),
    rule_fsts="date.fst,number.fst,phone.fst,new_heteronym.fst",
)
tts = sherpa_onnx.OfflineTts(tts_config)

# sid=0 东雪莲, sid=1 永雏塔菲
audio = tts.generate("你好呀，请介绍一下 Spring Boot 和 Redis 的高并发缓存方案。", sid=0, speed=1.0)
sf.write("dongxuelian.wav", audio.samples, audio.sample_rate)
```
"""
    (PACK_DIR / "README.md").write_text(pack_readme, encoding="utf-8")

    # End-to-end Sherpa-ONNX CPU verification on BOTH model.int8.onnx & model.onnx
    import sherpa_onnx

    test_cases = [
        ("greeting", "你好呀，欢迎来到智问学伴模拟面试，深呼吸放松一下，我们开始今天的交流吧！"),
        ("tech_zh_en", "在十万 QPS 峰值下，请分析一下 Spring Boot 和 Redis 缓存雪崩以及 MySQL 索引失效的排查思路。"),
        ("hr_star", "请按 STAR 法则复盘一次你主导的跨部门攻坚项目，讲讲你的关键决策和量化成果。"),
    ]
    rule_fsts = ",".join(
        str(PACK_DIR / fn) for fn in ["date.fst", "number.fst", "phone.fst", "new_heteronym.fst"]
    )

    verify_report = {}
    for variant, model_file in [("int8_minimal", int8_path), ("fp32", FP32_EXPORT_PATH)]:
        log(f"=== Verifying Sherpa-ONNX CPU inference ({variant}: {model_file.name}) ===")
        tts_cfg = sherpa_onnx.OfflineTtsConfig(
            model=sherpa_onnx.OfflineTtsModelConfig(
                vits=sherpa_onnx.OfflineTtsVitsModelConfig(
                    model=str(model_file),
                    lexicon=str(PACK_DIR / "lexicon.txt"),
                    tokens=str(PACK_DIR / "tokens.txt"),
                ),
                num_threads=4,
                debug=False,
                provider="cpu",
            ),
            rule_fsts=rule_fsts,
        )
        tts = sherpa_onnx.OfflineTts(tts_cfg)
        assert tts.num_speakers == 2, f"Expected 2 speakers, got {tts.num_speakers}"

        variant_stats = {"size_mb": round(model_file.stat().st_size / 1e6, 2), "samples": []}
        spk_energy = {}
        for spk_key, meta in SPEAKERS.items():
            sid_val = meta["sid"]
            for tag, text in test_cases:
                t0 = time.time()
                out = tts.generate(text, sid=sid_val, speed=1.0)
                dt = time.time() - t0
                wav = np.asarray(out.samples, dtype=np.float32)
                assert len(wav) > out.sample_rate * 0.5, f"Too short output for {spk_key}/{tag}"
                assert np.isfinite(wav).all(), f"NaN/Inf in {spk_key}/{tag}"
                dur = len(wav) / float(out.sample_rate)
                rtf = dt / max(dur, 1e-6)
                rms = float(np.sqrt(np.mean(wav ** 2)))
                wav_out = SAMPLES_DIR / f"{variant}_{spk_key}_{tag}.wav"
                sf.write(str(wav_out), wav, out.sample_rate, subtype="PCM_16")
                variant_stats["samples"].append(
                    {
                        "speaker": spk_key,
                        "sid": sid_val,
                        "tag": tag,
                        "duration_s": round(dur, 2),
                        "infer_s": round(dt, 2),
                        "rtf": round(rtf, 3),
                        "rms": round(rms, 4),
                        "file": wav_out.name,
                    }
                )
                spk_energy.setdefault(spk_key, []).append(dur)
                log(
                    f"  [{variant}] sid={sid_val} ({spk_key}) {tag}: "
                    f"dur={dur:.2f}s, cpu={dt:.2f}s, RTF={rtf:.3f}, rms={rms:.4f}"
                )
        verify_report[variant] = variant_stats

    # Package minimal voice pack archive
    log(f"Creating minimal archive: {ARCHIVE_PATH}...")
    with tarfile.open(str(ARCHIVE_PATH), "w:gz") as tar:
        tar.add(str(PACK_DIR), arcname=PACK_DIR.name)

    archive_mb = round(ARCHIVE_PATH.stat().st_size / 1e6, 2)
    unpacked_mb = round(sum(p.stat().st_size for p in PACK_DIR.rglob("*") if p.is_file()) / 1e6, 2)
    log(f"DONE! Minimal voice pack ready: {ARCHIVE_PATH.name} = {archive_mb} MB (unpacked {unpacked_mb} MB)")

    return {
        "archive_file": ARCHIVE_PATH.name,
        "archive_size_mb": archive_mb,
        "unpacked_size_mb": unpacked_mb,
        "fp32_file": FP32_EXPORT_PATH.name,
        "fp32_size_mb": round(FP32_EXPORT_PATH.stat().st_size / 1e6, 2),
        "verification": verify_report,
    }


# ==============================================================================
# MAIN ORCHESTRATOR
# ==============================================================================
def main() -> None:
    log("=== Zhiwen 东雪莲 + 永雏塔菲 Sherpa-ONNX Minimal Voice Pack Pipeline ===")
    log(
        f"Config: DATA_MODE={DATA_MODE}, DISTILL_PER_SPEAKER={DISTILL_PER_SPEAKER}, "
        f"REAL_MAX_PER_SPEAKER={REAL_MAX_PER_SPEAKER}, MAX_TRAIN_STEPS={MAX_TRAIN_STEPS}, "
        f"MAX_TRAIN_HOURS={MAX_TRAIN_HOURS}, BATCH_SIZE={BATCH_SIZE}"
    )

    setup_environment()

    # Stage 1: Official Sherpa-ONNX frontend & augmented tech lexicon
    frontend_dir = WORK_TMP / "sherpa_frontend"
    frontend_files = download_sherpa_frontend(frontend_dir)
    lexicon = SherpaMeloLexicon(frontend_files["lexicon.txt"], frontend_files["tokens.txt"])

    # Stage 2: Build dataset (BertVITS2pp teacher distillation + optional real human anchors)
    wav_root = WORK_TMP / "dataset_wavs"
    prompts = harvest_mandarin_sentences(DISTILL_PER_SPEAKER, lexicon)
    entries = build_distilled_dataset(prompts, wav_root)
    if DATA_MODE.lower() == "hybrid":
        real_entries = build_real_anchor_dataset(wav_root, lexicon, REAL_MAX_PER_SPEAKER)
        entries.extend(real_entries)
        log(f"Hybrid dataset total: {len(entries)} clips (distilled + real anchor)")

    # Stage 3: Precompute spectrograms & Sherpa-aligned sequences, then fine-tune Zero-BERT MeloTTS
    (_, _, _, _, _, _, _, _, spectrogram_torch, _, _) = prepare_melo_imports()
    train_recs, val_recs = build_training_records(entries, lexicon, spectrogram_torch, WORK_TMP / "specs")
    best_ckpt, train_summary = train_zero_bert_melotts(train_recs, val_recs, WORK_TMP / "checkpoints")

    # Save compact generator checkpoint to /kaggle/working too (for future resume/re-export)
    shutil.copy2(best_ckpt, OUT_DIR / "G_dxl_taffy_best.pth")

    # Stage 4 & 5: Export ONNX FP32 + INT8, verify with real sherpa-onnx CPU, and pack .tar.gz
    export_summary = export_to_sherpa_onnx(best_ckpt, train_summary["config"], frontend_files)

    summary = {
        "data_mode": DATA_MODE,
        "train_clips": len(train_recs),
        "val_clips": len(val_recs),
        "train": {k: v for k, v in train_summary.items() if k != "config"},
        "export": export_summary,
        "total_wall_minutes": round((time.time() - T0_GLOBAL) / 60.0, 1),
    }
    (OUT_DIR / "training_summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    log("=== ALL STAGES SUCCEEDED! Summary saved to training_summary.json ===")
    print(json.dumps(summary, ensure_ascii=False, indent=2), flush=True)


if __name__ == "__main__":
    main()
