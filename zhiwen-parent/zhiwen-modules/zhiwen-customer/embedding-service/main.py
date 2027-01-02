import base64
import gc
import hashlib
import io
import os
import threading
import time
import wave
from pathlib import Path
from typing import List, Optional

import numpy as np
import requests
from fastapi import FastAPI, HTTPException, Query
from fastapi.responses import Response
from pydantic import BaseModel

app = FastAPI(title="Zhiwen Knowledge Embedding, Semantic Search, RapidOCR & Sherpa-ONNX TTS Service")

QDRANT_URL = os.getenv("QDRANT_URL", "http://qdrant:6333")
COLLECTION_NAME = os.getenv("COLLECTION_NAME", "zhiwen_knowledge")
EMBEDDING_MODEL_NAME = os.getenv("EMBEDDING_MODEL_NAME", "BAAI/bge-small-zh-v1.5")
CACHE_DIR = os.getenv("FASTEMBED_CACHE_PATH", "/tmp/fastembed")
OCR_ONLY_MODE = os.getenv("OCR_ONLY_MODE", "false").strip().lower() in ("1", "true", "yes")
OCR_IDLE_UNLOAD_SECONDS = max(0, int(os.getenv("OCR_IDLE_UNLOAD_SECONDS", "0") or "0"))
OCR_DET_LIMIT_SIDE_LEN = max(320, int(os.getenv("OCR_DET_LIMIT_SIDE_LEN", "960") or "960"))
OCR_MAX_SIDE_LEN = max(640, int(os.getenv("OCR_MAX_SIDE_LEN", "1280") or "1280"))
OCR_MAX_IMAGE_MB = max(1, int(os.getenv("OCR_MAX_IMAGE_MB", "15") or "15"))
OCR_MAX_BATCH_PAGES = max(1, int(os.getenv("OCR_MAX_BATCH_PAGES", "12") or "12"))
QDRANT_TIMEOUT_SEC = float(os.getenv("QDRANT_TIMEOUT_SEC", "3.0") or "3.0")

model = None
_ocr_engine = None
_ocr_last_used = 0.0
_ocr_lock = threading.Lock()

# Sherpa-ONNX 2-speaker TTS (sid=0 东雪莲, sid=1 永雏塔菲) — lazy-loaded, disk-cached, idle-unloaded
TTS_ENABLED = os.getenv("TTS_ENABLED", "false").strip().lower() in ("1", "true", "yes")
TTS_MODEL_DIR = Path(os.getenv("TTS_MODEL_DIR", "/app/tts-models"))
TTS_MODEL_FILE = os.getenv("TTS_MODEL_FILE", "model.onnx")
TTS_CACHE_DIR = Path(os.getenv("TTS_CACHE_DIR", "/app/tts-cache"))
TTS_CACHE_MAX_BYTES = max(50, int(os.getenv("TTS_CACHE_MAX_MB", "300") or "300")) * 1024 * 1024
TTS_NUM_THREADS = max(1, min(4, int(os.getenv("TTS_NUM_THREADS", "2") or "2")))
TTS_IDLE_UNLOAD_SECONDS = max(0, int(os.getenv("TTS_IDLE_UNLOAD_SECONDS", "600") or "600"))
TTS_MAX_TEXT_LEN = max(40, int(os.getenv("TTS_MAX_TEXT_LEN", "360") or "360"))
TTS_NOISE_SCALE = float(os.getenv("TTS_NOISE_SCALE", "0.6") or "0.6")
TTS_NOISE_SCALE_W = float(os.getenv("TTS_NOISE_SCALE_W", "0.8") or "0.8")

_tts_engine = None
_tts_last_used = 0.0
_tts_lock = threading.Lock()
_tts_cache_lock = threading.Lock()
_tts_model_sig = ""


def _ocr_idle_reaper():
    global _ocr_engine, _tts_engine
    while True:
        time.sleep(30)
        now = time.time()
        if _ocr_engine is not None and OCR_IDLE_UNLOAD_SECONDS > 0:
            if now - _ocr_last_used >= OCR_IDLE_UNLOAD_SECONDS:
                with _ocr_lock:
                    if _ocr_engine is not None and time.time() - _ocr_last_used >= OCR_IDLE_UNLOAD_SECONDS:
                        _ocr_engine = None
                        gc.collect()
                        print("RapidOCR idle timeout reached; unloaded engine to reclaim memory.")
        if _tts_engine is not None and TTS_IDLE_UNLOAD_SECONDS > 0:
            if now - _tts_last_used >= TTS_IDLE_UNLOAD_SECONDS:
                if _tts_lock.acquire(blocking=False):
                    try:
                        if _tts_engine is not None and time.time() - _tts_last_used >= TTS_IDLE_UNLOAD_SECONDS:
                            _tts_engine = None
                            gc.collect()
                            print("Sherpa-ONNX TTS idle timeout reached; unloaded engine to reclaim memory.")
                    finally:
                        _tts_lock.release()


@app.on_event("startup")
def load_model():
    global model
    if OCR_IDLE_UNLOAD_SECONDS > 0 or TTS_IDLE_UNLOAD_SECONDS > 0:
        threading.Thread(target=_ocr_idle_reaper, daemon=True, name="idle-reaper").start()
    if TTS_ENABLED:
        TTS_CACHE_DIR.mkdir(parents=True, exist_ok=True)
    if OCR_ONLY_MODE:
        print("Started in OCR_ONLY_MODE (2C2G lightweight). Skipping FastEmbed BGE model; RapidOCR/TTS will lazy-load on demand.")
        return
    from fastembed import TextEmbedding

    print(f"Loading {EMBEDDING_MODEL_NAME} model from {CACHE_DIR}...")
    model = TextEmbedding(model_name=EMBEDDING_MODEL_NAME, cache_dir=CACHE_DIR)
    print("Embedding model loaded successfully! RapidOCR/TTS will lazy-load on demand.")


def get_ocr_engine():
    """Lazy-load RapidAI/RapidOCR (PP-OCRv4 mobile) with low-memory ONNX Runtime options."""
    global _ocr_engine, _ocr_last_used
    _ocr_last_used = time.time()
    if _ocr_engine is not None:
        return _ocr_engine
    with _ocr_lock:
        if _ocr_engine is not None:
            return _ocr_engine
        import onnxruntime as ort
        import rapidocr.inference_engine.onnxruntime.main as ort_main
        from rapidocr import ModelType, OCRVersion, RapidOCR

        # Guard against ONNX Runtime 1.29 graph-optimizer & arena spikes inside low-memory containers
        if not getattr(ort_main, "_zhiwen_low_mem_patched", False):
            orig_is = ort_main.InferenceSession

            def _low_mem_is(*args, **kwargs):
                so = kwargs.get("sess_options") or ort.SessionOptions()
                so.log_severity_level = 4
                so.enable_cpu_mem_arena = False
                so.enable_mem_pattern = False
                so.graph_optimization_level = ort.GraphOptimizationLevel.ORT_DISABLE_ALL
                so.intra_op_num_threads = 1
                so.inter_op_num_threads = 1
                kwargs["sess_options"] = so
                return orig_is(*args, **kwargs)

            ort_main.InferenceSession = _low_mem_is
            ort_main._zhiwen_low_mem_patched = True

        _ocr_engine = RapidOCR(
            params={
                "Det.ocr_version": OCRVersion.PPOCRV4,
                "Det.model_type": ModelType.MOBILE,
                "Det.limit_type": "max",
                "Det.limit_side_len": OCR_DET_LIMIT_SIDE_LEN,
                "Rec.ocr_version": OCRVersion.PPOCRV4,
                "Rec.model_type": ModelType.MOBILE,
                "Global.use_cls": False,
                "Global.max_side_len": OCR_MAX_SIDE_LEN,
            }
        )
        _ocr_last_used = time.time()
        print("RapidAI/RapidOCR (PP-OCRv4 mobile) initialized!")
        return _ocr_engine


def _decode_base64_image(raw_b64: str) -> bytes:
    if not raw_b64:
        raise HTTPException(status_code=400, detail="imageBase64 is empty")
    data = raw_b64.strip()
    if "," in data and data.startswith("data:"):
        data = data.split(",", 1)[1]
    try:
        img_bytes = base64.b64decode(data)
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid base64 image payload")
    if not img_bytes:
        raise HTTPException(status_code=400, detail="Decoded image bytes are empty")
    if len(img_bytes) > OCR_MAX_IMAGE_MB * 1024 * 1024:
        raise HTTPException(status_code=413, detail=f"Single image exceeds {OCR_MAX_IMAGE_MB}MB limit")
    return img_bytes


_embed_lock = threading.Lock()
MAX_IMAGE_PIXELS = 25_000_000
MAX_IMAGE_DIM = 8192


def _validate_image_dimensions(img_bytes: bytes):
    """Pre-check PNG/JPEG/WebP dimensions with Pillow before OCR to block decompression bomb OOM."""
    try:
        from PIL import Image
        import io
        Image.MAX_IMAGE_PIXELS = MAX_IMAGE_PIXELS
        with Image.open(io.BytesIO(img_bytes)) as im:
            w, h = im.size
            if w <= 0 or h <= 0 or w > MAX_IMAGE_DIM or h > MAX_IMAGE_DIM or (w * h) > MAX_IMAGE_PIXELS:
                raise HTTPException(status_code=413, detail=f"Image dimensions too large ({w}x{h})")
    except HTTPException:
        raise
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid or unsupported image format")


def _run_ocr_bytes(img_bytes: bytes):
    global _ocr_last_used
    _validate_image_dimensions(img_bytes)
    engine = get_ocr_engine()
    t0 = time.time()
    with _ocr_lock:
        res = engine(img_bytes)
        _ocr_last_used = time.time()
    elapsed_ms = int((time.time() - t0) * 1000)

    txts = list(getattr(res, "txts", None) or [])
    scores = list(getattr(res, "scores", None) or [])
    boxes_raw = getattr(res, "boxes", None)

    lines = []
    for idx, txt in enumerate(txts):
        clean_txt = str(txt).strip()
        if not clean_txt:
            continue
        score = round(float(scores[idx]), 4) if idx < len(scores) else 0.0
        box = None
        if boxes_raw is not None and idx < len(boxes_raw):
            try:
                box = [[round(float(p[0]), 1), round(float(p[1]), 1)] for p in boxes_raw[idx]]
            except Exception:
                box = None
        lines.append({"text": clean_txt, "score": score, "box": box})

    full_text = "\n".join(item["text"] for item in lines)
    gc.collect()
    return {
        "engine": "RapidAI/RapidOCR",
        "text": full_text,
        "lines": lines,
        "lineCount": len(lines),
        "elapsedMs": elapsed_ms,
    }


@app.get("/health")
def health():
    model_path = TTS_MODEL_DIR / TTS_MODEL_FILE
    return {
        "status": "ok",
        "mode": "ocr-only" if OCR_ONLY_MODE else "embedding+ocr",
        "collection": COLLECTION_NAME,
        "embeddingLoaded": model is not None,
        "ocr": "RapidAI/RapidOCR (PP-OCRv4 mobile)",
        "ocrLoaded": _ocr_engine is not None,
        "ttsEnabled": TTS_ENABLED,
        "ttsLoaded": _tts_engine is not None,
        "ttsModelExists": model_path.is_file(),
    }


def _tts_model_paths():
    model_path = TTS_MODEL_DIR / TTS_MODEL_FILE
    lexicon_path = TTS_MODEL_DIR / "lexicon.txt"
    tokens_path = TTS_MODEL_DIR / "tokens.txt"
    fst_names = ["date.fst", "number.fst", "phone.fst", "new_heteronym.fst"]
    fsts = [str(TTS_MODEL_DIR / n) for n in fst_names if (TTS_MODEL_DIR / n).is_file()]
    return model_path, lexicon_path, tokens_path, fsts


def _get_tts_engine():
    global _tts_engine, _tts_last_used, _tts_model_sig
    if not TTS_ENABLED:
        raise HTTPException(status_code=503, detail="TTS service is disabled")
    model_path, lexicon_path, tokens_path, fsts = _tts_model_paths()
    if not (model_path.is_file() and lexicon_path.is_file() and tokens_path.is_file()):
        raise HTTPException(status_code=503, detail=f"TTS model files missing in {TTS_MODEL_DIR}")
    _tts_last_used = time.time()
    if _tts_engine is not None:
        return _tts_engine
    import sherpa_onnx

    st = model_path.stat()
    _tts_model_sig = f"{model_path.name}:{st.st_size}:{int(st.st_mtime)}"
    cfg = sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            vits=sherpa_onnx.OfflineTtsVitsModelConfig(
                model=str(model_path),
                lexicon=str(lexicon_path),
                tokens=str(tokens_path),
                noise_scale=TTS_NOISE_SCALE,
                noise_scale_w=TTS_NOISE_SCALE_W,
                length_scale=1.0,
            ),
            num_threads=TTS_NUM_THREADS,
            debug=False,
            provider="cpu",
        ),
        rule_fsts=",".join(fsts),
        max_num_sentences=1,
    )
    _tts_engine = sherpa_onnx.OfflineTts(cfg)
    _tts_last_used = time.time()
    print(f"Sherpa-ONNX TTS loaded: {model_path.name}, speakers={_tts_engine.num_speakers}, sr={_tts_engine.sample_rate}")
    return _tts_engine


def _pcm16_wav_bytes(samples, sample_rate: int) -> tuple[bytes, int]:
    arr = np.asarray(samples, dtype=np.float32)
    if arr.size == 0:
        raise ValueError("Empty synthesized audio")
    arr = np.clip(arr, -1.0, 1.0)
    pcm = (arr * 32767.0).astype(np.int16)
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(int(sample_rate))
        wf.writeframes(pcm.tobytes())
    dur_ms = int(round(arr.size * 1000.0 / float(sample_rate)))
    return buf.getvalue(), dur_ms


def _prune_tts_cache_if_needed():
    if not TTS_CACHE_DIR.is_dir():
        return
    files = []
    total = 0
    for p in TTS_CACHE_DIR.glob("*.wav"):
        try:
            st = p.stat()
            files.append((st.st_mtime, st.st_size, p))
            total += st.st_size
        except OSError:
            pass
    if total <= TTS_CACHE_MAX_BYTES:
        return
    files.sort(key=lambda x: x[0])
    target = int(TTS_CACHE_MAX_BYTES * 0.8)
    for _, sz, p in files:
        if total <= target:
            break
        try:
            p.unlink()
            total -= sz
        except OSError:
            pass


def _tts_cache_path(sid: int, speed: float, text: str) -> Path:
    model_path = TTS_MODEL_DIR / TTS_MODEL_FILE
    sig = _tts_model_sig
    if not sig and model_path.is_file():
        st = model_path.stat()
        sig = f"{model_path.name}:{st.st_size}:{int(st.st_mtime)}"
    key = hashlib.sha256(f"{sig}|{sid}|{speed:.2f}|{text}".encode("utf-8")).hexdigest()
    return TTS_CACHE_DIR / f"{key}.wav"


class TtsRequest(BaseModel):
    text: str
    sid: int = 0
    speed: float = 1.0


@app.get("/tts/health")
def tts_health():
    model_path, lexicon_path, tokens_path, fsts = _tts_model_paths()
    cache_files = len(list(TTS_CACHE_DIR.glob("*.wav"))) if TTS_CACHE_DIR.is_dir() else 0
    return {
        "status": "ok" if (TTS_ENABLED and model_path.is_file()) else "disabled",
        "enabled": TTS_ENABLED,
        "loaded": _tts_engine is not None,
        "modelFile": TTS_MODEL_FILE,
        "modelExists": model_path.is_file() and lexicon_path.is_file() and tokens_path.is_file(),
        "fstCount": len(fsts),
        "numSpeakers": int(_tts_engine.num_speakers) if _tts_engine is not None else 2,
        "sampleRate": int(_tts_engine.sample_rate) if _tts_engine is not None else 44100,
        "numThreads": TTS_NUM_THREADS,
        "cacheFiles": cache_files,
        "busy": _tts_lock.locked(),
    }


@app.post("/tts")
def tts_synthesize(req: TtsRequest):
    global _tts_last_used
    if not TTS_ENABLED:
        raise HTTPException(status_code=503, detail="TTS service is disabled")
    clean_text = " ".join((req.text or "").replace("\r", " ").replace("\n", " ").split()).strip()
    if not clean_text:
        raise HTTPException(status_code=400, detail="text is empty")
    if len(clean_text) > TTS_MAX_TEXT_LEN:
        clean_text = clean_text[:TTS_MAX_TEXT_LEN]
    sid = max(0, min(1, int(req.sid)))
    speed = max(0.8, min(1.3, float(req.speed or 1.0)))

    # 1. Disk cache hit -> 0 CPU, instant response
    TTS_CACHE_DIR.mkdir(parents=True, exist_ok=True)
    cache_file = _tts_cache_path(sid, speed, clean_text)
    if cache_file.is_file() and cache_file.stat().st_size > 44:
        try:
            data = cache_file.read_bytes()
            os.utime(cache_file, None)
            dur_ms = int(round((len(data) - 44) * 1000.0 / (44100.0 * 2.0)))
            return Response(
                content=data,
                media_type="audio/wav",
                headers={
                    "X-TTS-Cache": "HIT",
                    "X-TTS-Infer-Ms": "0",
                    "X-TTS-Duration-Ms": str(max(0, dur_ms)),
                },
            )
        except OSError:
            pass

    # 2. Fair lock acquisition (prevents 2 vCPU thrashing under bursts)
    if not _tts_lock.acquire(timeout=12.0):
        raise HTTPException(status_code=429, detail="TTS engine is busy, please retry or use local voice pack")
    try:
        engine = _get_tts_engine()
        t0 = time.time()
        audio = engine.generate(clean_text, sid=sid, speed=speed)
        infer_ms = int((time.time() - t0) * 1000)
        wav_bytes, dur_ms = _pcm16_wav_bytes(audio.samples, audio.sample_rate)
        _tts_last_used = time.time()
    except HTTPException:
        raise
    except Exception as ex:
        raise HTTPException(status_code=500, detail=f"Sherpa-ONNX TTS failed: {ex}")
    finally:
        _tts_lock.release()

    # 3. Atomic cache save
    try:
        with _tts_cache_lock:
            tmp_file = cache_file.with_suffix(".tmp")
            tmp_file.write_bytes(wav_bytes)
            tmp_file.replace(cache_file)
            _prune_tts_cache_if_needed()
    except OSError:
        pass

    return Response(
        content=wav_bytes,
        media_type="audio/wav",
        headers={
            "X-TTS-Cache": "MISS",
            "X-TTS-Infer-Ms": str(infer_ms),
            "X-TTS-Duration-Ms": str(dur_ms),
        },
    )


class EmbedRequest(BaseModel):
    text: str


@app.post("/embed")
def embed(req: EmbedRequest):
    if model is None:
        raise HTTPException(status_code=503, detail="Embedding disabled in OCR_ONLY_MODE")
    with _embed_lock:
        vec = list(model.embed([req.text]))[0]
    return {"vector": [round(float(v), 6) for v in vec]}


class OcrRequest(BaseModel):
    imageBase64: str


class OcrBatchRequest(BaseModel):
    imagesBase64: List[str]


@app.post("/ocr")
def ocr_single(req: OcrRequest):
    img_bytes = _decode_base64_image(req.imageBase64)
    try:
        return _run_ocr_bytes(img_bytes)
    except HTTPException:
        raise
    except Exception as ex:
        raise HTTPException(status_code=500, detail=f"RapidOCR failed: {ex}")


@app.post("/ocr/batch")
def ocr_batch(req: OcrBatchRequest):
    if not req.imagesBase64:
        return {"engine": "RapidAI/RapidOCR", "text": "", "pages": [], "pageCount": 0, "elapsedMs": 0}
    if len(req.imagesBase64) > OCR_MAX_BATCH_PAGES:
        raise HTTPException(status_code=400, detail=f"Batch OCR supports at most {OCR_MAX_BATCH_PAGES} pages per request")
    t0 = time.time()
    pages = []
    texts = []
    for idx, b64 in enumerate(req.imagesBase64):
        img_bytes = _decode_base64_image(b64)
        page_res = _run_ocr_bytes(img_bytes)
        pages.append(
            {
                "page": idx + 1,
                "text": page_res["text"],
                "lineCount": page_res["lineCount"],
                "elapsedMs": page_res["elapsedMs"],
            }
        )
        if page_res["text"]:
            texts.append(page_res["text"])
    return {
        "engine": "RapidAI/RapidOCR",
        "text": "\n\n".join(texts),
        "pages": pages,
        "pageCount": len(pages),
        "elapsedMs": int((time.time() - t0) * 1000),
    }


class SearchRequest(BaseModel):
    query: str
    limit: int = 3


def _execute_search(raw_query: str, limit: int):
    if model is None:
        return {"hits": []}
    from urllib.parse import unquote

    clean_q = unquote(raw_query or "").strip()
    while "%" in clean_q:
        new_q = unquote(clean_q)
        if new_q == clean_q:
            break
        clean_q = new_q
    if not clean_q:
        return {"hits": []}
    safe_limit = max(1, min(int(limit or 3), 20))
    vec = list(model.embed([clean_q]))[0]
    vec_list = [round(float(v), 6) for v in vec]

    search_payload = {"vector": vec_list, "limit": safe_limit, "with_payload": True}
    try:
        resp = requests.post(
            f"{QDRANT_URL}/collections/{COLLECTION_NAME}/points/search",
            json=search_payload,
            timeout=QDRANT_TIMEOUT_SEC,
        )
        if resp.status_code == 200:
            data = resp.json()
            hits = []
            for item in data.get("result", []):
                payload = item.get("payload", {})
                hits.append(
                    {
                        "id": item.get("id"),
                        "score": round(item.get("score", 0.0), 4),
                        "question": payload.get("question", ""),
                        "answer": payload.get("answer", ""),
                        "category": payload.get("category", ""),
                        "keywords": payload.get("keywords", ""),
                    }
                )
            return {"hits": hits}
    except Exception as e:
        print(f"Error querying Qdrant: {e}")
    return {"hits": []}


@app.get("/search")
def search(q: str = Query(..., description="Query text"), limit: int = 3):
    return _execute_search(q, limit)


@app.post("/search")
def search_post(req: SearchRequest):
    return _execute_search(req.query, req.limit)
