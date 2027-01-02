from __future__ import annotations

import logging
import os
import time
from pathlib import Path
from typing import Any, Dict, List

from course_reco.data import CourseDataset, _load_processed, make_synthetic_dataset
from course_reco.retrieval import HybridRetriever, KnowledgeState
from service.ease_reranker import EaseMultiObjectiveReranker, TraceJsonV1Auditor
from service.mapping_adapter import CourseMappingAdapter

logger = logging.getLogger("drag_service")

class DragModelHolder:
    """Singleton holder for DRAG-KP4SR dataset, retriever, and semantic adapter."""

    _instance: DragModelHolder | None = None

    def __init__(self, data_root: Path | None = None):
        if data_root is None:
            env_root = os.getenv("MOOC_DATA_ROOT", "").strip()
            if env_root:
                data_root = Path(env_root)
            else:
                base_dir = Path(__file__).resolve().parent.parent
                data_root = base_dir / "data" / "MOOCCubeX" / "processed"

        started = time.perf_counter()
        logger.info("Initializing DRAG-KP4SR Knowledge Graph & Hybrid Retriever from %s...", data_root)

        if data_root.exists() and (data_root / "course_meta.json").exists():
            self.dataset = _load_processed(data_root)
            self.data_source = "MOOCCubeX-Official"
        else:
            logger.warning("Processed MOOCCubeX directory not found at %s. Falling back to synthetic dataset.", data_root)
            self.dataset = make_synthetic_dataset(seed=2027, users=100, courses=50)
            self.data_source = "Synthetic-Fallback"

        self.adapter = CourseMappingAdapter(sorted(self.dataset.course_meta.keys()))

        # HybridRetriever with Lexical BM25 + Graph Prerequisite + Field scoring
        self.retriever = HybridRetriever(
            self.dataset.course_text,
            self.dataset.course_meta,
            self.dataset.prerequisite_edges,
            dense_model=None,  # CPU friendly
            course_concepts=self.dataset.course_concepts,
            decay=0.3,
            max_path_length=2,
            cache_size=1024,
        )

        # Closed-form EASE + MO/PRR Multi-Objective Reranker (Chapter 5 Equations 5-11 ~ 5-18)
        self.ease_reranker = EaseMultiObjectiveReranker(
            course_ids=sorted(self.dataset.course_meta.keys()),
            sequences=self.dataset.sequences,
            course_concepts=self.dataset.course_concepts,
            l2_reg=50.0,
        )

        cost = time.perf_counter() - started
        logger.info(
            "DRAG-KP4SR+EASE-MO engine initialized in %.2fs: %d courses, %d prereq edges, %d sequences, easeFitted=%s.",
            cost,
            len(self.dataset.course_meta),
            len(self.dataset.prerequisite_edges),
            len(self.dataset.sequences),
            self.ease_reranker.ease_fitted,
        )

    @classmethod
    def get_instance(cls) -> DragModelHolder:
        if cls._instance is None:
            cls._instance = DragModelHolder()
        return cls._instance

    def sync_course(self, course_payload: Dict[str, Any]) -> Dict[str, Any]:
        """Hot-sync a newly published or updated platform course into live catalog & knowledge graph (thread-safe)."""
        if not hasattr(self, "_lock"):
            import threading
            self._lock = threading.RLock()
        with self._lock:
            bus_id = course_payload.get("courseId") or course_payload.get("id")
            title = str(course_payload.get("courseName") or course_payload.get("title") or "").strip()
            if not bus_id or not title:
                return {"synced": False, "reason": "courseId and title are required"}

            doc_id = f"C_BUS_{bus_id}"
            skills_raw = course_payload.get("skills") or course_payload.get("concepts") or []
            if isinstance(skills_raw, str):
                concepts = [s.strip() for s in skills_raw.replace("，", ",").split(",") if s.strip()]
            elif isinstance(skills_raw, list):
                concepts = [str(s).strip() for s in skills_raw if str(s).strip()]
            else:
                concepts = []
            field_name = str(course_payload.get("field") or course_payload.get("categoryName") or "计算机科学与技术")
            desc = str(course_payload.get("description") or title)

            self.dataset.course_meta[doc_id] = {
                "name": title,
                "field": field_name,
                "businessId": int(bus_id) if str(bus_id).isdigit() else bus_id,
            }
            self.dataset.course_text[doc_id] = f"{title} {desc} {' '.join(concepts)}"
            if concepts:
                self.dataset.course_concepts[doc_id] = concepts
                prereqs = course_payload.get("prerequisites") or []
                if isinstance(prereqs, str):
                    prereqs = [p.strip() for p in prereqs.replace("，", ",").split(",") if p.strip()]
                for pre in prereqs:
                    for c in concepts[:3]:
                        edge = (str(pre), str(c))
                        if edge not in self.dataset.prerequisite_edges:
                            self.dataset.prerequisite_edges.append(edge)

            # Synchronize course adapter mapping if present so new course IDs stay consistent
            if hasattr(self, "adapter") and self.adapter is not None and hasattr(self.adapter, "register_course"):
                try:
                    self.adapter.register_course(doc_id, self.dataset.course_meta[doc_id])
                except Exception:
                    pass

            # Refresh hybrid retriever and EASE reranker atomically
            new_retriever = HybridRetriever(
                self.dataset.course_text,
                self.dataset.course_meta,
                self.dataset.prerequisite_edges,
                dense_model=None,
                course_concepts=self.dataset.course_concepts,
                decay=0.3,
                max_path_length=2,
                cache_size=1024,
            )
            new_reranker = EaseMultiObjectiveReranker(
                course_ids=sorted(self.dataset.course_meta.keys()),
                sequences=self.dataset.sequences,
                course_concepts=self.dataset.course_concepts,
                l2_reg=50.0,
            )
            self.retriever = new_retriever
            self.ease_reranker = new_reranker
            return {
                "synced": True,
                "docId": doc_id,
                "catalogCourses": len(self.dataset.course_meta),
                "prerequisiteEdges": len(self.dataset.prerequisite_edges),
                "easeFitted": self.ease_reranker.ease_fitted,
            }

    def predict(self, payload: Dict[str, Any]) -> Dict[str, Any]:
        """Execute DRAG-KP4SR sequential ranking and knowledge path inference."""
        started = time.perf_counter()

        user_id = payload.get("userId")
        raw_history = payload.get("historyCourseIds") or []
        intended_role = str(payload.get("intendedRole") or "")
        top_skills = payload.get("topSkills") or []
        top_k = max(1, min(int(payload.get("topK") or 12), 30))
        preferred_difficulty = int(payload.get("preferredDifficulty") or 2)
        skill_weights = payload.get("skillWeights") or {}
        skill_gaps = [str(g) for g in (payload.get("skillGaps") or []) if str(g).strip()]
        enrolled_course_ids = {int(eid) for eid in (payload.get("enrolledCourseIds") or []) if str(eid).isdigit()}

        # 1. Map business history into dataset IDs
        dataset_history: List[str] = []
        for item in raw_history:
            did = self.adapter.to_dataset_id(item)
            if did and (not dataset_history or did != dataset_history[-1]):
                dataset_history.append(did)

        # Cold-start fallback if history is empty
        if not dataset_history:
            seed_kw = " ".join(top_skills + skill_gaps + [intended_role])
            seed_did = self.adapter.to_dataset_id(None, keywords=seed_kw)
            dataset_history = [seed_did]

        # 2. Build dynamic KnowledgeState (Mastered with decay, Frontier BFS)
        t_stage1 = time.perf_counter()
        state: KnowledgeState = self.retriever.build_state(dataset_history)

        top_mastered = [
            self.adapter.clean_concept_name(c)
            for c in sorted(state.mastered_weights, key=lambda x: (-state.mastered_weights[x], x))[:10]
        ]
        top_frontier = [
            self.adapter.clean_concept_name(c)
            for c in sorted(state.frontier_weights, key=lambda x: (-state.frontier_weights[x], x))[:10]
        ]

        # 3. Hybrid search (BM25 + Graph + Field)
        raw_candidates = self.retriever.search(
            dataset_history,
            top_k=max(top_k * 2, 16),
            mode="hybrid",
            use_frontier=True,
            exclude=dataset_history,
        )
        recall_ms = (time.perf_counter() - t_stage1) * 1000.0

        # 4. EASE closed-form fusion + MO/PRR Multi-Objective Reranking
        t_stage2 = time.perf_counter()
        rerank_policy = str(payload.get("rerankPolicy") or "EASE-MO").strip().upper()
        lambda_red = float(payload.get("lambdaRed") if payload.get("lambdaRed") is not None else 0.08)
        lambda_nov = float(payload.get("lambdaNov") if payload.get("lambdaNov") is not None else 0.08)

        evidence_by_doc = {ev.doc_id: ev for ev in raw_candidates}
        cand_doc_ids = [ev.doc_id for ev in raw_candidates]
        ease_score_map = self.ease_reranker.ease_scores(dataset_history, cand_doc_ids)

        # Normalize DRAG score within candidate pool and fuse with EASE closed-form score
        drag_raw = {ev.doc_id: float(ev.score) for ev in raw_candidates}
        d_vals = list(drag_raw.values()) or [0.0]
        d_lo, d_hi = min(d_vals), max(d_vals)
        fused_scores: Dict[str, float] = {}
        for cid in cand_doc_ids:
            d_norm = (drag_raw[cid] - d_lo) / (d_hi - d_lo) if d_hi - d_lo > 1e-9 else 1.0
            e_norm = ease_score_map.get(cid, 0.5)
            fused_scores[cid] = 0.65 * d_norm + 0.35 * e_norm

        reranked_doc_ids, rerank_metrics = self.ease_reranker.rerank(
            candidate_ids=cand_doc_ids,
            base_scores=fused_scores,
            top_k=min(len(cand_doc_ids), max(top_k * 2, top_k)),
            policy=rerank_policy,
            lambda_red=lambda_red,
            lambda_nov=lambda_nov,
        )
        rerank_ms = (time.perf_counter() - t_stage2) * 1000.0

        # 5. Prerequisite path extraction
        path_evidences = self.retriever.path_evidence(dataset_history, top_k=10, use_frontier=True)
        evidence_paths_text = [p.text for p in path_evidences]

        # 6. Format results compatible with Java AlgorithmCandidateDTO
        t_stage3 = time.perf_counter()
        results: List[Dict[str, Any]] = []
        # BUG-46: 显式过滤用户已选课程，防止重复推荐
        seen_bus_ids = set(enrolled_course_ids)
        delivered_doc_ids: List[str] = []
        item_nov_map = rerank_metrics.get("itemNoveltyMap") or {}

        for offset, doc_id in enumerate(reranked_doc_ids):
            evidence = evidence_by_doc[doc_id]
            bus_id = self.adapter.to_business_id(
                evidence.doc_id, candidate_offset=offset, exclude_ids=seen_bus_ids
            )
            if bus_id in enrolled_course_ids:
                continue
            seen_bus_ids.add(bus_id)
            delivered_doc_ids.append(doc_id)

            align_info = self.adapter.get_alignment_info(bus_id)
            align_confidence = align_info.get("score", 0.85) if align_info else 0.85

            # Real normalized score from DRAG frontier + EASE closed-form (avoid artificial 80~99 inflation)
            fused_val = fused_scores.get(doc_id, float(evidence.score))
            clamped = max(0.0, min(1.0, float(fused_val)))
            norm_score = round(clamped * 100.0, 1)

            tag = "知识前沿突破" if offset < 3 else ("EASE多目标优选" if offset < 7 else "图谱综合推荐")

            # BUG-33: 专属拓扑证据链匹配，避免全局 evidence_paths 粗暴复制
            candidate_paths = [
                p for p in evidence_paths_text
                if evidence.doc_id in p or any(c in p for c in top_frontier[:3])
            ]
            if not candidate_paths and evidence_paths_text:
                candidate_paths = [evidence_paths_text[offset % len(evidence_paths_text)]]

            features = {
                "rawCourseCode": evidence.doc_id,
                "algorithmScore": norm_score,
                "easeScore": round(float(ease_score_map.get(doc_id, 0.0)), 4),
                "noveltyScore": round(float(item_nov_map.get(doc_id, 0.0)), 3),
                "rerankPolicy": rerank_policy,
                "rerankRank": len(results) + 1,
                "evidenceKind": evidence.kind,
                "evidenceText": evidence.text[:120] if evidence.text else "",
                "masteredConcepts": top_mastered[:5],
                "frontierConcepts": top_frontier[:5],
                "evidencePaths": candidate_paths[:2],
                "alignmentConfidence": align_confidence,
            }

            results.append({
                "courseId": bus_id,
                "score": norm_score,
                "matchTag": tag,
                "features": features,
            })

            if len(results) >= top_k:
                break

        # Recompute exact delivered Top-K ILD & Novelty metrics and build verifiable TraceJSON-v1
        delivered_metrics = self.ease_reranker.compute_list_metrics(delivered_doc_ids)
        delivered_metrics.update({
            "candidatePoolSize": len(cand_doc_ids),
            "catalogSize": self.ease_reranker.num_items,
            "easeFitted": self.ease_reranker.ease_fitted,
        })
        delivery_ms = (time.perf_counter() - t_stage3) * 1000.0
        total_ms = round((time.perf_counter() - started) * 1000.0, 2)

        trace_json = TraceJsonV1Auditor.build_trace(
            user_id=user_id,
            intended_role=intended_role,
            policy=rerank_policy,
            lambda_red=lambda_red,
            lambda_nov=lambda_nov,
            top_k=len(results),
            input_snapshot={
                "userId": user_id,
                "datasetHistory": dataset_history,
                "intendedRole": intended_role,
                "topK": top_k,
            },
            recall_snapshot={
                "frontierCount": len(state.frontier),
                "candidateDocIds": cand_doc_ids,
            },
            rerank_snapshot={
                "policy": rerank_policy,
                "rerankedDocIds": reranked_doc_ids[: len(results)],
                "ild": delivered_metrics["ild"],
                "novelty": delivered_metrics["novelty"],
            },
            delivery_snapshot={
                "courseIds": [r["courseId"] for r in results],
                "scores": [r["score"] for r in results],
            },
            stage_latencies_ms={
                "INPUT_STATE": 0.1,
                "DRAG_FRONTIER_RECALL": recall_ms,
                "EASE_MO_RERANK": rerank_ms,
                "DELIVERY_SNAPSHOT": delivery_ms,
            },
            metrics=delivered_metrics,
        )

        # Attach full traceAudit onto first candidate's features for seamless Java SPI pass-through
        if results:
            results[0]["features"]["traceAudit"] = trace_json

        return {
            "code": 200,
            "msg": "success",
            "engine": "DRAG-KP4SR+EASE-MO",
            "latencyMs": total_ms,
            "rerankMetrics": delivered_metrics,
            "traceJson": trace_json,
            "knowledgeState": {
                "masteredCount": len(state.mastered),
                "frontierCount": len(state.frontier),
                "topMastered": top_mastered,
                "topFrontier": top_frontier,
                "evidencePaths": evidence_paths_text,
            },
            "data": results,
        }
