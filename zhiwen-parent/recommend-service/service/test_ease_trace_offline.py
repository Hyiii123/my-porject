import copy
import sys
import unittest
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
if str(BASE_DIR) not in sys.path:
    sys.path.insert(0, str(BASE_DIR))

from service.ease_reranker import TraceJsonV1Auditor
from service.model_holder import DragModelHolder


class TestEaseMoAndTraceOffline(unittest.TestCase):
    """Pure offline unit test (zero sockets / zero local ports)."""

    @classmethod
    def setUpClass(cls):
        cls.holder = DragModelHolder.get_instance()

    def test_ease_fitted_and_predict_mo(self):
        self.assertTrue(self.holder.ease_reranker.ease_fitted)
        res = self.holder.predict({
            "userId": 1001,
            "historyCourseIds": [1, 4, 8],
            "intendedRole": "Java全栈架构师",
            "topSkills": ["Java", "SpringBoot", "MySQL"],
            "topK": 6,
            "rerankPolicy": "EASE-MO",
        })
        self.assertEqual(res["code"], 200)
        self.assertEqual(res["engine"], "DRAG-KP4SR+EASE-MO")
        self.assertTrue(len(res["data"]) > 0)
        self.assertIn("traceJson", res)
        self.assertIn("rerankMetrics", res)
        self.assertGreater(res["rerankMetrics"]["ild"], 0.0)
        self.assertGreater(res["rerankMetrics"]["novelty"], 0.0)
        # First candidate carries traceAudit for Java SPI pass-through
        self.assertIn("traceAudit", res["data"][0]["features"])

        # Verify TraceJSON-v1 passes independent SHA-256 + contract audit
        audit = TraceJsonV1Auditor.verify_trace(res["traceJson"])
        self.assertTrue(audit["verified"], f"Audit failed: {audit}")
        self.assertTrue(audit["hashChainValid"])
        self.assertTrue(audit["stageContractValid"])

    def test_predict_prr_policy(self):
        res = self.holder.predict({
            "userId": 1002,
            "historyCourseIds": [2, 5],
            "intendedRole": "大模型应用工程师",
            "topK": 5,
            "rerankPolicy": "EASE-PRR",
        })
        self.assertEqual(res["code"], 200)
        self.assertEqual(res["traceJson"]["policyConfig"]["rerankPolicy"], "EASE-PRR")
        self.assertTrue(TraceJsonV1Auditor.verify_trace(res["traceJson"])["verified"])

    def test_trace_tamper_and_contract_detection(self):
        res = self.holder.predict({"userId": 1003, "historyCourseIds": [1], "topK": 4})
        clean = res["traceJson"]

        # 1. Tamper stage outputHash -> hashChainValid must fail
        tampered = copy.deepcopy(clean)
        tampered["stages"][1]["outputHash"] = "f" * 64
        rep1 = TraceJsonV1Auditor.verify_trace(tampered)
        self.assertFalse(rep1["verified"])
        self.assertFalse(rep1["hashChainValid"])

        # 2. Truncate terminal stage -> stageContractValid must fail
        truncated = copy.deepcopy(clean)
        truncated["stages"] = truncated["stages"][:-1]
        truncated["finalChainHash"] = truncated["stages"][-1]["chainHash"]
        rep2 = TraceJsonV1Auditor.verify_trace(truncated)
        self.assertFalse(rep2["verified"])
        self.assertTrue(rep2["hashChainValid"])
        self.assertFalse(rep2["stageContractValid"])

        # 3. Inject TIMEOUT status -> stageContractValid must fail
        timeout_tr = copy.deepcopy(clean)
        timeout_tr["stages"][2]["status"] = "TIMEOUT"
        rep3 = TraceJsonV1Auditor.verify_trace(timeout_tr)
        self.assertFalse(rep3["verified"])
        self.assertFalse(rep3["stageContractValid"])

    def test_catalog_course_hot_sync(self):
        before_courses = len(self.holder.dataset.course_meta)
        before_edges = len(self.holder.dataset.prerequisite_edges)
        sync_res = self.holder.sync_course({
            "courseId": 99001,
            "title": "云原生服务网格与eBPF可观测性实战",
            "field": "云计算与云原生",
            "skills": ["eBPF", "Istio", "Prometheus"],
            "prerequisites": ["Linux内核基础"],
            "description": "面向生产级云原生平台的零侵入可观测性实战课程",
        })
        self.assertTrue(sync_res["synced"])
        self.assertEqual(sync_res["docId"], "C_BUS_99001")
        self.assertGreaterEqual(sync_res["catalogCourses"], before_courses + 1)
        self.assertGreaterEqual(sync_res["prerequisiteEdges"], before_edges + 1)
        self.assertTrue(sync_res["easeFitted"])

    def test_cold_start_empty_history_content_channel_fallback(self):
        res = self.holder.predict({
            "userId": 1009,
            "historyCourseIds": [],
            "intendedRole": "Java 后端架构师",
            "topSkills": ["Java", "SpringBoot", "MySQL"],
            "topK": 5,
            "rerankPolicy": "EASE-MO",
        })
        self.assertEqual(res["code"], 200)
        self.assertTrue(len(res["data"]) > 0)
        self.assertLessEqual(len(res["data"]), 5)
        self.assertTrue(TraceJsonV1Auditor.verify_trace(res["traceJson"])["verified"])

    def test_history_deduplication_and_topk_limit(self):
        history = [1, 4, 8]
        res = self.holder.predict({
            "userId": 1010,
            "historyCourseIds": history,
            "intendedRole": "Java全栈架构师",
            "topSkills": ["Java", "Redis"],
            "topK": 3,
            "rerankPolicy": "EASE-MO",
        })
        self.assertEqual(res["code"], 200)
        returned_ids = [item["courseId"] for item in res["data"]]
        self.assertLessEqual(len(returned_ids), 3)
        for hid in history:
            self.assertNotIn(hid, returned_ids)


if __name__ == "__main__":
    unittest.main(verbosity=2)
