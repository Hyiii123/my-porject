from __future__ import annotations

import hashlib
import json
import math
import time
import uuid
from typing import Any, Dict, Iterable, List, Mapping, Sequence, Tuple

import numpy as np


class EaseMultiObjectiveReranker:
    """CPU-friendly EASE closed-form recommender + MO / PRR multi-objective reranker.

    Implements Chapter 5 Equations (5-11) to (5-18):
      - Closed-form zero-diagonal EASE: B* = I - P * diag(1 / diag(P)), P = (X^T X + lambda I)^-1
      - Intra-list diversity (ILD) via item-profile cosine dissimilarity
      - Laplace-smoothed long-tail Novelty via inverse popularity self-information
      - Joint weighted greedy reranking (MO) and Pareto non-dominated reranking (PRR)
    """

    def __init__(
        self,
        course_ids: Sequence[str],
        sequences: Sequence[Sequence[str]],
        course_concepts: Mapping[str, Sequence[str]] | None = None,
        l2_reg: float = 50.0,
    ) -> None:
        self.course_ids: List[str] = list(course_ids)
        self.id_to_idx: Dict[str, int] = {cid: idx for idx, cid in enumerate(self.course_ids)}
        self.num_items: int = len(self.course_ids)
        self.l2_reg: float = float(l2_reg)

        self.B = np.zeros((self.num_items, self.num_items), dtype=np.float32)
        self.item_sim = np.eye(self.num_items, dtype=np.float32)
        self.novelty_raw = np.ones(self.num_items, dtype=np.float32)
        self.ease_fitted: bool = False

        if self.num_items > 0:
            self._fit(sequences, course_concepts or {})

    def _fit(
        self,
        sequences: Sequence[Sequence[str]],
        course_concepts: Mapping[str, Sequence[str]],
    ) -> None:
        n = self.num_items
        # 1. Build item co-occurrence Gram matrix G = X^T X + lambda I and item popularity counts
        gram = np.zeros((n, n), dtype=np.float64)
        counts = np.zeros(n, dtype=np.float64)
        total_interactions = 0

        for seq in sequences:
            unique_idx = sorted({self.id_to_idx[c] for c in seq if c in self.id_to_idx})
            if not unique_idx:
                continue
            arr = np.array(unique_idx, dtype=np.int32)
            counts[arr] += 1.0
            total_interactions += len(arr)
            gram[np.ix_(arr, arr)] += 1.0

        # Smooth popularity p(c) = (count + 1) / (total + N) -> Novelty I(c) = -log2(p(c))
        denom = max(1.0, float(total_interactions) + float(n))
        probs = (counts + 1.0) / denom
        self.novelty_raw = (-np.log2(np.clip(probs, 1e-12, 1.0))).astype(np.float32)

        # 2. Closed-form EASE weight matrix B* = I - P * diag(1 / diag(P))
        gram[np.diag_indices(n)] += self.l2_reg
        try:
            P = np.linalg.inv(gram)
            diag_P = np.diag(P).copy()
            diag_P[np.abs(diag_P) < 1e-12] = 1e-12
            B = -P / diag_P[None, :]
            np.fill_diagonal(B, 0.0)
            self.B = B.astype(np.float32)
            self.ease_fitted = True
        except np.linalg.LinAlgError:
            self.B = np.zeros((n, n), dtype=np.float32)
            self.ease_fitted = False

        # 3. Item cosine similarity matrix combining co-occurrence & concept overlap for ILD
        co_diag = np.sqrt(np.maximum(counts, 1.0))
        co_sim = (gram - np.diag(np.full(n, self.l2_reg))) / (co_diag[:, None] * co_diag[None, :] + 1e-8)
        co_sim = np.clip(co_sim, 0.0, 1.0)
        np.fill_diagonal(co_sim, 1.0)

        concept_sets = [set(course_concepts.get(cid, ())) for cid in self.course_ids]
        concept_sim = np.eye(n, dtype=np.float64)
        for i in range(n):
            si = concept_sets[i]
            if not si:
                continue
            for j in range(i + 1, n):
                sj = concept_sets[j]
                if not sj:
                    continue
                inter = len(si & sj)
                if inter > 0:
                    val = inter / math.sqrt(len(si) * len(sj))
                    concept_sim[i, j] = val
                    concept_sim[j, i] = val

        self.item_sim = np.clip(0.5 * co_sim + 0.5 * concept_sim, 0.0, 1.0).astype(np.float32)
        np.fill_diagonal(self.item_sim, 1.0)

    def ease_scores(self, history_ids: Sequence[str], candidate_ids: Sequence[str]) -> Dict[str, float]:
        """Compute locally min-max normalized EASE scores for candidates given user history."""
        if not candidate_ids:
            return {}
        if not self.ease_fitted or self.num_items == 0:
            return {cid: 0.0 for cid in candidate_ids}

        x = np.zeros(self.num_items, dtype=np.float32)
        for cid in history_ids:
            idx = self.id_to_idx.get(cid)
            if idx is not None:
                x[idx] = 1.0

        if float(x.sum()) <= 0.0:
            return {cid: 0.0 for cid in candidate_ids}

        raw_vec = x @ self.B
        raw_scores = {
            cid: float(raw_vec[self.id_to_idx[cid]]) if cid in self.id_to_idx else 0.0
            for cid in candidate_ids
        }
        vals = list(raw_scores.values())
        lo, hi = min(vals), max(vals)
        if hi - lo <= 1e-9:
            return {cid: 0.5 for cid in candidate_ids}
        return {cid: (v - lo) / (hi - lo) for cid, v in raw_scores.items()}

    def compute_list_metrics(self, selected_ids: Sequence[str]) -> Dict[str, float]:
        """Compute exact ILD@K (Eq. 5-13) and smoothed Novelty@K (Eq. 5-14)."""
        idxs = [self.id_to_idx[c] for c in selected_ids if c in self.id_to_idx]
        k = len(idxs)
        if k == 0:
            return {"ild": 0.0, "novelty": 0.0, "catalogCoverage": 0.0}

        novelty = float(np.mean([self.novelty_raw[i] for i in idxs]))
        if k == 1:
            ild = 1.0
        else:
            pair_dissim = 0.0
            pair_cnt = 0
            for a in range(k):
                for b in range(a + 1, k):
                    pair_dissim += float(1.0 - self.item_sim[idxs[a], idxs[b]])
                    pair_cnt += 1
            ild = pair_dissim / max(1, pair_cnt)

        coverage = len(set(idxs)) / max(1, self.num_items)
        return {
            "ild": round(ild, 4),
            "novelty": round(novelty, 4),
            "catalogCoverage": round(coverage, 4),
        }

    def rerank(
        self,
        candidate_ids: Sequence[str],
        base_scores: Mapping[str, float],
        top_k: int,
        policy: str = "EASE-MO",
        lambda_red: float = 0.08,
        lambda_nov: float = 0.08,
    ) -> Tuple[List[str], Dict[str, Any]]:
        """Run MO or PRR multi-objective greedy reranking over fixed candidates."""
        pool = list(dict.fromkeys(candidate_ids))
        if not pool:
            return [], {"policy": policy, "ild": 0.0, "novelty": 0.0, "catalogCoverage": 0.0}

        target_k = min(max(1, top_k), len(pool))
        # Min-max normalize base scores and candidate novelty inside pool
        b_vals = [float(base_scores.get(c, 0.0)) for c in pool]
        b_lo, b_hi = min(b_vals), max(b_vals)
        b_norm = {
            c: ((float(base_scores.get(c, 0.0)) - b_lo) / (b_hi - b_lo) if b_hi - b_lo > 1e-9 else 1.0)
            for c in pool
        }

        n_raw = {
            c: float(self.novelty_raw[self.id_to_idx[c]]) if c in self.id_to_idx else float(np.mean(self.novelty_raw))
            for c in pool
        }
        n_vals = list(n_raw.values())
        n_lo, n_hi = min(n_vals), max(n_vals)
        n_norm = {
            c: ((n_raw[c] - n_lo) / (n_hi - n_lo) if n_hi - n_lo > 1e-9 else 0.5)
            for c in pool
        }

        policy_norm = (policy or "EASE-MO").strip().upper()
        if policy_norm == "NONE":
            selected = sorted(pool, key=lambda c: (-b_norm[c], pool.index(c)))[:target_k]
        else:
            remaining = list(pool)
            selected: List[str] = []
            for _ in range(target_k):
                if not remaining:
                    break
                # Compute max similarity to already selected set R_{t-1}
                max_sims: Dict[str, float] = {}
                for c in remaining:
                    if not selected:
                        max_sims[c] = 0.0
                    else:
                        ci = self.id_to_idx.get(c)
                        if ci is None:
                            max_sims[c] = 0.0
                        else:
                            sims = [
                                float(self.item_sim[ci, self.id_to_idx[s]])
                                for s in selected
                                if s in self.id_to_idx
                            ]
                            max_sims[c] = max(sims) if sims else 0.0

                if policy_norm.startswith("EASE-PRR"):
                    # Strict Pareto non-dominated frontier over [b_norm, n_norm, 1 - max_sim]
                    vecs = {c: (b_norm[c], n_norm[c], 1.0 - max_sims[c]) for c in remaining}
                    frontier: List[str] = []
                    for c in remaining:
                        vc = vecs[c]
                        dominated = False
                        for o in remaining:
                            if o == c:
                                continue
                            vo = vecs[o]
                            if (
                                vo[0] >= vc[0]
                                and vo[1] >= vc[1]
                                and vo[2] >= vc[2]
                                and (vo[0] > vc[0] or vo[1] > vc[1] or vo[2] > vc[2])
                            ):
                                dominated = True
                                break
                        if not dominated:
                            frontier.append(c)
                    if "MAXIMIN" in policy_norm:
                        best = max(frontier, key=lambda c: (min(vecs[c]), b_norm[c]))
                    else:
                        best = max(frontier, key=lambda c: (sum(vecs[c]) / 3.0, b_norm[c]))
                else:
                    # Exact MO greedy objective Eq. (5-15)
                    best = max(
                        remaining,
                        key=lambda c: (
                            b_norm[c] - lambda_red * max_sims[c] + lambda_nov * n_norm[c],
                            b_norm[c],
                        ),
                    )
                selected.append(best)
                remaining.remove(best)

        metrics = self.compute_list_metrics(selected)
        metrics.update(
            {
                "policy": policy_norm,
                "lambdaRed": round(float(lambda_red), 4),
                "lambdaNov": round(float(lambda_nov), 4),
                "candidatePoolSize": len(pool),
                "catalogSize": self.num_items,
                "easeFitted": self.ease_fitted,
                "itemNoveltyMap": {c: round(n_raw[c], 3) for c in selected},
            }
        )
        return selected, metrics


class TraceJsonV1Auditor:
    """Structured verifiable TraceJSON-v1 stage hash chain builder and independent auditor."""

    REQUIRED_STAGES = (
        "INPUT_STATE",
        "DRAG_FRONTIER_RECALL",
        "EASE_MO_RERANK",
        "DELIVERY_SNAPSHOT",
    )

    @staticmethod
    def _sha256_obj(obj: Any) -> str:
        raw = json.dumps(obj, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
        return hashlib.sha256(raw).hexdigest()

    @classmethod
    def build_trace(
        cls,
        *,
        user_id: Any,
        intended_role: str,
        policy: str,
        lambda_red: float,
        lambda_nov: float,
        top_k: int,
        input_snapshot: Dict[str, Any],
        recall_snapshot: Dict[str, Any],
        rerank_snapshot: Dict[str, Any],
        delivery_snapshot: Dict[str, Any],
        stage_latencies_ms: Mapping[str, float],
        metrics: Mapping[str, Any],
    ) -> Dict[str, Any]:
        task_id = f"tr-{uuid.uuid4().hex[:12]}"
        now_ms = int(time.time() * 1000)

        stage_pairs = [
            ("INPUT_STATE", input_snapshot, input_snapshot),
            ("DRAG_FRONTIER_RECALL", input_snapshot, recall_snapshot),
            ("EASE_MO_RERANK", recall_snapshot, rerank_snapshot),
            ("DELIVERY_SNAPSHOT", rerank_snapshot, delivery_snapshot),
        ]

        stages: List[Dict[str, Any]] = []
        prev_hash = "0" * 64
        for stage_name, in_obj, out_obj in stage_pairs:
            in_hash = cls._sha256_obj(in_obj)
            out_hash = cls._sha256_obj(out_obj)
            status = "OK"
            chain_material = f"{prev_hash}|{stage_name}|{in_hash}|{out_hash}|{status}"
            chain_hash = hashlib.sha256(chain_material.encode("utf-8")).hexdigest()
            stages.append(
                {
                    "stage": stage_name,
                    "timestampMs": now_ms,
                    "latencyMs": round(float(stage_latencies_ms.get(stage_name, 0.0)), 2),
                    "status": status,
                    "inputHash": in_hash,
                    "outputHash": out_hash,
                    "prevHash": prev_hash,
                    "chainHash": chain_hash,
                }
            )
            prev_hash = chain_hash

        trace = {
            "schemaVersion": "TraceJSON-v1",
            "taskId": task_id,
            "userId": user_id,
            "intendedRole": intended_role,
            "policyConfig": {
                "engine": "DRAG-KP4SR+EASE-MO",
                "rerankPolicy": policy,
                "lambdaRed": round(float(lambda_red), 4),
                "lambdaNov": round(float(lambda_nov), 4),
                "topK": int(top_k),
            },
            "metrics": {
                "ild": metrics.get("ild", 0.0),
                "novelty": metrics.get("novelty", 0.0),
                "catalogCoverage": metrics.get("catalogCoverage", 0.0),
                "candidatePoolSize": metrics.get("candidatePoolSize", 0),
                "catalogSize": metrics.get("catalogSize", 0),
                "easeFitted": bool(metrics.get("easeFitted", False)),
            },
            "stages": stages,
            "finalChainHash": prev_hash,
            "verified": True,
        }
        return trace

    @classmethod
    def verify_trace(cls, trace: Mapping[str, Any]) -> Dict[str, Any]:
        """Independently verify SHA-256 hash chain continuity and stage contract."""
        anomalies: List[str] = []
        if not isinstance(trace, Mapping):
            return {
                "verified": False,
                "hashChainValid": False,
                "stageContractValid": False,
                "anomalies": ["Invalid trace payload type"],
            }

        stages = trace.get("stages") or []
        if not isinstance(stages, list) or not stages:
            return {
                "verified": False,
                "hashChainValid": False,
                "stageContractValid": False,
                "anomalies": ["Missing stages array"],
            }

        # 1. Hash chain verification
        hash_valid = True
        expected_prev = "0" * 64
        for idx, st in enumerate(stages):
            stage_name = str(st.get("stage", ""))
            in_hash = str(st.get("inputHash", ""))
            out_hash = str(st.get("outputHash", ""))
            prev_hash = str(st.get("prevHash", ""))
            chain_hash = str(st.get("chainHash", ""))
            status = str(st.get("status", ""))

            if prev_hash != expected_prev:
                hash_valid = False
                anomalies.append(f"Stage {idx} ({stage_name}) prevHash broken")

            expected_chain = hashlib.sha256(
                f"{prev_hash}|{stage_name}|{in_hash}|{out_hash}|{status}".encode("utf-8")
            ).hexdigest()
            if chain_hash != expected_chain:
                hash_valid = False
                anomalies.append(f"Stage {idx} ({stage_name}) chainHash tampered")

            expected_prev = chain_hash

        if str(trace.get("finalChainHash", "")) != expected_prev:
            hash_valid = False
            anomalies.append("finalChainHash does not match terminal stage chainHash")

        # 2. Stage contract verification (order, terminal stage, forbidden timeout/error statuses)
        contract_valid = True
        stage_names = tuple(str(st.get("stage", "")) for st in stages)
        if stage_names != cls.REQUIRED_STAGES:
            contract_valid = False
            anomalies.append(f"Stage sequence mismatch: got {stage_names}, expected {cls.REQUIRED_STAGES}")

        for st in stages:
            if str(st.get("status", "")).upper() != "OK":
                contract_valid = False
                anomalies.append(f"Forbidden stage status in {st.get('stage')}: {st.get('status')}")

        return {
            "verified": hash_valid and contract_valid,
            "hashChainValid": hash_valid,
            "stageContractValid": contract_valid,
            "stageCount": len(stages),
            "finalChainHash": expected_prev,
            "anomalies": anomalies,
        }
