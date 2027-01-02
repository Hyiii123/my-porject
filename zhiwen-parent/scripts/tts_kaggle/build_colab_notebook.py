#!/usr/bin/env python3
"""Package train_dxl_taffy_sherpa.py into a Google Colab Free T4 optimized .ipynb notebook."""

import json
import py_compile
import shutil
import sys
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
SRC_PY = BASE_DIR / "train_dxl_taffy_sherpa.py"
NB_PATH = BASE_DIR / "zhiwen_dxl_taffy_sherpa_colab.ipynb"


def make_lines(s: str) -> list[str]:
    lines = s.splitlines(keepends=True)
    return lines if lines else [""]


def build(stage_upload_path: Path | None = None) -> None:
    py_compile.compile(str(SRC_PY), doraise=True)
    code_text = SRC_PY.read_text(encoding="utf-8")

    nb = {
        "nbformat": 4,
        "nbformat_minor": 0,
        "metadata": {
            "colab": {
                "name": "zhiwen_dxl_taffy_sherpa_colab.ipynb",
                "provenance": [],
                "gpuType": "T4",
            },
            "kernelspec": {"display_name": "Python 3", "name": "python3"},
            "language_info": {"name": "python"},
            "accelerator": "GPU",
        },
        "cells": [
            {
                "cell_type": "markdown",
                "metadata": {},
                "source": make_lines(
                    "# 智问学伴 — 东雪莲 (`sid=0`) & 永雏塔菲 (`sid=1`) Sherpa-ONNX 语音极简包（Colab T4 自动训练）\n\n"
                    "- **教师模型**：`KdaiP/BertVITS2pp_finetuned` (`东雪莲.pt` + `永雏塔菲.pt`) 蒸馏纯净 44.1kHz 中英双语 + 面试语料\n"
                    "- **音色锚定**：混合 `XzJosh/audiodataset` 严格筛选的高质量原声切片 (`DATA_MODE=hybrid`)\n"
                    "- **学生模型**：零 BERT 微调 `myshell-ai/MeloTTS-Chinese`（纯 VITS2 声学主干，112 音素，双说话人热启动）\n"
                    "- **Colab Free T4 优化配置**：750 蒸馏 + 350 原声锚定/人（约 2,200 条纯净语音）、4,500 步微调（约 60–90 分钟），单次免费 T4 会话即可完整跑通并产出 ~50 MB 语音极简包！\n"
                ),
            },
            {
                "cell_type": "code",
                "execution_count": None,
                "metadata": {},
                "outputs": [],
                "source": make_lines(
                    "# Cell 1: 检查 T4 GPU、创建临时目录 & 安装无冲突依赖\n"
                    "!mkdir -p /content/tmp_zhiwen_tts /content/zhiwen_tts_out\n"
                    "!nvidia-smi\n"
                    '!pip install -q --upgrade "transformers>=4.48.0" "huggingface_hub>=0.26.0" '
                    "soundfile librosa pypinyin jieba g2p_en nltk inflect wordsegment "
                    'fast-langdetect split-lang cn2an numba "onnx>=1.16.0" "onnxruntime>=1.18.0" '
                    '"sherpa-onnx>=1.10.30" tqdm loguru\n'
                    'print("Colab dependencies installed successfully!")\n'
                ),
            },
            {
                "cell_type": "code",
                "execution_count": None,
                "metadata": {},
                "outputs": [],
                "source": make_lines(
                    "%%writefile /content/tmp_zhiwen_tts/train_dxl_taffy_sherpa.py\n" + code_text
                ),
            },
            {
                "cell_type": "code",
                "execution_count": None,
                "metadata": {},
                "outputs": [],
                "source": make_lines(
                    "# Cell 3: 启动全流程自动化训练与 Sherpa-ONNX 极简包导出（独立子进程，防旧模块缓存）\n"
                    "import os, subprocess, sys\n"
                    "env = os.environ.copy()\n"
                    'env["ZHIWEN_SKIP_PIP"] = "1"\n'
                    'env["ZHIWEN_DATA_MODE"] = "hybrid"\n'
                    'env["ZHIWEN_DISTILL_PER_SPK"] = "750"\n'
                    'env["ZHIWEN_REAL_MAX_PER_SPK"] = "350"\n'
                    'env["ZHIWEN_MAX_STEPS"] = "4500"\n'
                    'env["ZHIWEN_MAX_HOURS"] = "2.2"\n'
                    'env["ZHIWEN_BATCH_SIZE"] = "8"\n'
                    'env["ZHIWEN_NUM_WORKERS"] = "0"\n'
                    'env["TORCHDYNAMO_DISABLE"] = "1"\n'
                    'env["TORCH_COMPILE_DISABLE"] = "1"\n'
                    'env["PYTHONUNBUFFERED"] = "1"\n'
                    'proc = subprocess.run([sys.executable, "-u", "/content/tmp_zhiwen_tts/train_dxl_taffy_sherpa.py"], env=env)\n'
                    "if proc.returncode != 0:\n"
                    '    raise RuntimeError(f"Training pipeline exited with code {proc.returncode}")\n'
                ),
            },
            {
                "cell_type": "code",
                "execution_count": None,
                "metadata": {},
                "outputs": [],
                "source": make_lines(
                    "# Cell 4: 产物核验、双角色 Sherpa-ONNX 试听与自动下载链接\n"
                    "import json\n"
                    "from pathlib import Path\n"
                    "from IPython.display import Audio, display\n\n"
                    'out_dir = Path("/content/zhiwen_tts_out")\n'
                    'summary_path = out_dir / "training_summary.json"\n'
                    "if summary_path.exists():\n"
                    '    print(summary_path.read_text(encoding="utf-8"))\n\n'
                    'samples_dir = out_dir / "samples"\n'
                    'for wav in sorted(samples_dir.glob("int8_minimal_*.wav")):\n'
                    '    print("Sample:", wav.name)\n'
                    "    display(Audio(str(wav)))\n\n"
                    'archive = out_dir / "zhiwen-tts-dxl-taffy-sherpa-minimal.tar.gz"\n'
                    "if archive.exists():\n"
                    '    print(f"READY FOR DOWNLOAD: {archive} ({archive.stat().st_size / 1e6:.2f} MB)")\n'
                ),
            },
        ],
    }

    NB_PATH.write_text(json.dumps(nb, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"COLAB_NB_OK: {NB_PATH} ({NB_PATH.stat().st_size} bytes)")

    if stage_upload_path is not None:
        stage_upload_path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(NB_PATH, stage_upload_path)
        print(f"STAGED_OK: {stage_upload_path} ({stage_upload_path.stat().st_size} bytes)")


if __name__ == "__main__":
    stage = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    build(stage)
