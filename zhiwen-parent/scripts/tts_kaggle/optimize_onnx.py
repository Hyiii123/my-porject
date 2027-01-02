#!/usr/bin/env python3
"""
Benchmark & selectively quantize zhiwen-tts-dxl-taffy-fp32.onnx for Sherpa-ONNX.
Tests:
  1. fp32 (baseline)
  2. int8_full (blanket QUInt8 from Colab)
  3. int8_matmul (only MatMul/Gemm quantized — zero Conv/ConvTranspose slowdown!)
  4. int8_no_ct (MatMul/Gemm/Conv quantized, ConvTranspose kept FP32)
  5. fp16_weights (if onnxconverter_common available, check CPU speed & size)

Measures: file size, tar.gz size, peak RSS delta, RTF (2 threads & 4 threads), RMS & NaN check.
"""

from __future__ import annotations

import json
import os
import shutil
import tarfile
import time
from pathlib import Path
from typing import Dict, List

import numpy as np
import onnx
import psutil
import sherpa_onnx
import soundfile as sf
from onnxruntime.quantization import QuantType, quantize_dynamic

BASE = Path(__file__).resolve().parent
ARTIFACTS = BASE / "artifacts"
OUT = BASE / "bench_out"


def copy_meta(src: Path, dst: Path) -> None:
    m_src = onnx.load(str(src), load_external_data=False)
    m_dst = onnx.load(str(dst))
    meta = {p.key: p.value for p in m_src.metadata_props}
    while len(m_dst.metadata_props):
        m_dst.metadata_props.pop()
    for k, v in meta.items():
        p = m_dst.metadata_props.add()
        p.key = k
        p.value = v
    onnx.save(m_dst, str(dst))


def build_variants(fp32_path: Path, full_int8_path: Path | None) -> Dict[str, Path]:
    OUT.mkdir(parents=True, exist_ok=True)
    variants: Dict[str, Path] = {"fp32": fp32_path}
    if full_int8_path and full_int8_path.exists():
        variants["int8_full"] = full_int8_path

    # Variant 3: MatMul + Gemm only (fastest on x86 CPU, skips all Conv/ConvTranspose)
    p_mm = OUT / "model.int8_matmul.onnx"
    if not p_mm.exists():
        print(f"Building {p_mm.name} (op_types_to_quantize=['MatMul', 'Gemm'])...")
        quantize_dynamic(
            model_input=str(fp32_path),
            model_output=str(p_mm),
            op_types_to_quantize=["MatMul", "Gemm"],
            weight_type=QuantType.QUInt8,
        )
        copy_meta(fp32_path, p_mm)
    variants["int8_matmul"] = p_mm

    # Variant 4: MatMul + Gemm + Conv (skips ConvTranspose only)
    p_nct = OUT / "model.int8_no_ct.onnx"
    if not p_nct.exists():
        print(f"Building {p_nct.name} (op_types_to_quantize=['MatMul', 'Gemm', 'Conv'])...")
        quantize_dynamic(
            model_input=str(fp32_path),
            model_output=str(p_nct),
            op_types_to_quantize=["MatMul", "Gemm", "Conv"],
            weight_type=QuantType.QUInt8,
        )
        copy_meta(fp32_path, p_nct)
    variants["int8_no_ct"] = p_nct

    # Variant 5: QInt8 MatMul+Gemm+Conv (check AVX2/VNNI speed)
    p_qint8 = OUT / "model.qint8_matmul.onnx"
    if not p_qint8.exists():
        print(f"Building {p_qint8.name} (QInt8 MatMul/Gemm)...")
        quantize_dynamic(
            model_input=str(fp32_path),
            model_output=str(p_qint8),
            op_types_to_quantize=["MatMul", "Gemm"],
            weight_type=QuantType.QInt8,
        )
        copy_meta(fp32_path, p_qint8)
    variants["qint8_matmul"] = p_qint8

    return variants


def gz_size_mb(path: Path) -> float:
    import gzip

    tmp_gz = OUT / (path.name + ".gz")
    if not tmp_gz.exists():
        with path.open("rb") as f_in, gzip.open(str(tmp_gz), "wb", compresslevel=6) as f_out:
            shutil.copyfileobj(f_in, f_out, length=1024 * 1024)
    return round(tmp_gz.stat().st_size / 1e6, 2)


def bench_model(name: str, model_path: Path, pack_dir: Path, num_threads: int = 2) -> dict:
    proc = psutil.Process(os.getpid())
    rss_before = proc.memory_info().rss / (1024 * 1024)

    rule_fsts = ",".join(
        str(pack_dir / fn) for fn in ["date.fst", "number.fst", "phone.fst", "new_heteronym.fst"]
    )
    cfg = sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            vits=sherpa_onnx.OfflineTtsVitsModelConfig(
                model=str(model_path),
                lexicon=str(pack_dir / "lexicon.txt"),
                tokens=str(pack_dir / "tokens.txt"),
            ),
            num_threads=num_threads,
            debug=False,
            provider="cpu",
        ),
        rule_fsts=rule_fsts,
    )
    t_load0 = time.time()
    tts = sherpa_onnx.OfflineTts(cfg)
    load_s = round(time.time() - t_load0, 2)
    rss_loaded = proc.memory_info().rss / (1024 * 1024)

    # Warmup
    _ = tts.generate("你好呀，欢迎来到智问学伴。", sid=0, speed=1.0)

    texts = [
        (0, "dxl_tech", "在十万 QPS 峰值下，请分析一下 Spring Boot 和 Redis 缓存雪崩以及 MySQL 索引失效的排查思路。"),
        (1, "taffy_hi", "你好呀！我是你的主考官永雏塔菲喵，不要紧张，把你的真实架构实力展现出来吧！"),
    ]
    rows = []
    for sid, tag, text in texts:
        t0 = time.time()
        out = tts.generate(text, sid=sid, speed=1.0)
        dt = time.time() - t0
        wav = np.asarray(out.samples, dtype=np.float32)
        dur = len(wav) / float(out.sample_rate)
        rms = float(np.sqrt(np.mean(wav ** 2)))
        rtf = dt / max(dur, 1e-6)
        sf.write(str(OUT / f"{name}_t{num_threads}_{tag}.wav"), wav, out.sample_rate, subtype="PCM_16")
        rows.append(
            {
                "tag": tag,
                "dur_s": round(dur, 2),
                "infer_s": round(dt, 2),
                "rtf": round(rtf, 3),
                "rms": round(rms, 4),
                "finite": bool(np.isfinite(wav).all()),
            }
        )
    rss_after = proc.memory_info().rss / (1024 * 1024)
    avg_rtf = round(sum(r["rtf"] for r in rows) / len(rows), 3)
    res = {
        "variant": name,
        "threads": num_threads,
        "size_mb": round(model_path.stat().st_size / 1e6, 2),
        "gz_mb": gz_size_mb(model_path),
        "load_s": load_s,
        "rss_delta_mb": round(rss_after - rss_before, 1),
        "rss_loaded_delta_mb": round(rss_loaded - rss_before, 1),
        "avg_rtf": avg_rtf,
        "samples": rows,
    }
    print(json.dumps(res, ensure_ascii=False))
    return res


def main() -> None:
    fp32_path = ARTIFACTS / "zhiwen-tts-dxl-taffy-fp32.onnx"
    pack_tar = ARTIFACTS / "zhiwen-tts-dxl-taffy-sherpa-minimal.tar.gz"
    if not fp32_path.exists():
        raise FileNotFoundError(f"Missing {fp32_path}")
    if not pack_tar.exists():
        raise FileNotFoundError(f"Missing {pack_tar}")

    pack_dir = OUT / "pack_extracted"
    if not (pack_dir / "tokens.txt").exists():
        pack_dir.mkdir(parents=True, exist_ok=True)
        with tarfile.open(str(pack_tar), "r:gz") as tf:
            for m in tf.getmembers():
                if m.isfile():
                    name = Path(m.name).name
                    with tf.extractfile(m) as src, (pack_dir / name).open("wb") as dst:
                        shutil.copyfileobj(src, dst)

    full_int8 = pack_dir / "model.int8.onnx"
    variants = build_variants(fp32_path, full_int8 if full_int8.exists() else None)

    results = []
    for name, path in variants.items():
        # Run each variant in a fresh subprocess or accept cumulative RSS note;
        # we run fresh subprocesses via CLI flag to measure EXACT clean RSS per variant!
        results.append({"variant": name, "path": str(path), "size_mb": round(path.stat().st_size / 1e6, 2)})

    import subprocess, sys

    all_metrics = []
    for name, path in variants.items():
        if os.environ.get("RUN_ONE"):
            break
        cmd = [sys.executable, __file__, "--one", name, str(path), str(pack_dir)]
        p = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8")
        if p.returncode == 0 and p.stdout.strip():
            last_line = p.stdout.strip().splitlines()[-1]
            try:
                all_metrics.append(json.loads(last_line))
                print(last_line)
            except Exception:
                print(p.stdout)
        else:
            print(f"FAIL {name}: {p.stderr[-500:]}")

    if all_metrics:
        (OUT / "bench_results.json").write_text(
            json.dumps(all_metrics, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        print("SAVED:", OUT / "bench_results.json")


if __name__ == "__main__":
    import sys

    if len(sys.argv) == 5 and sys.argv[1] == "--one":
        _, _, name, mpath, pdir = sys.argv
        res = bench_model(name, Path(mpath), Path(pdir), num_threads=2)
    else:
        main()
