"""Unit tests for retrieval metrics and the RRF evaluation reference."""

from __future__ import annotations

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from retrieval_metrics import (
    average_precision,
    evaluate_runs,
    ndcg_at_k,
    precision_at_k,
    reciprocal_rank,
    reciprocal_rank_fusion,
    recall_at_k,
)


class RetrievalMetricTests(unittest.TestCase):
    def test_precision_recall_mrr_and_map(self) -> None:
        relevant = {1, 2}
        retrieved = [1, 3, 2]
        self.assertAlmostEqual(precision_at_k(retrieved, relevant, 3), 2 / 3)
        self.assertAlmostEqual(recall_at_k(retrieved, relevant, 3), 1.0)
        self.assertAlmostEqual(reciprocal_rank(retrieved, relevant), 1.0)
        self.assertAlmostEqual(average_precision(retrieved, relevant), 5 / 6)

    def test_ndcg_uses_graded_relevance(self) -> None:
        relevance = {1: 3, 2: 1}
        ideal = ndcg_at_k([1, 2, 3], relevance, 3)
        reversed_order = ndcg_at_k([2, 1, 3], relevance, 3)
        self.assertAlmostEqual(ideal, 1.0)
        self.assertLess(reversed_order, ideal)

    def test_duplicate_results_do_not_inflate_reciprocal_rank_positions(self) -> None:
        self.assertAlmostEqual(reciprocal_rank([9, 9, 1], {1}), 0.5)
        self.assertAlmostEqual(average_precision([1, 1, 2], {1, 2}), 1.0)

    def test_metrics_handle_empty_retrieval_and_empty_relevance(self) -> None:
        self.assertEqual(precision_at_k([], {1}, 5), 0.0)
        self.assertEqual(recall_at_k([1, 2], set(), 5), 0.0)
        self.assertEqual(reciprocal_rank([1, 2], set()), 0.0)
        self.assertEqual(average_precision([1, 2], set()), 0.0)
        self.assertEqual(ndcg_at_k([1, 2], {}, 5), 0.0)

    def test_evaluate_runs_macro_averages_queries(self) -> None:
        report = evaluate_runs(
            {"q1": {1: 3}, "q2": {2: 2}},
            {
                "baseline": {"q1": [1], "q2": [3, 2]},
                "empty": {"q1": [], "q2": []},
            },
            k=2,
        )
        self.assertAlmostEqual(report["baseline"]["recall@2"], 1.0)
        self.assertAlmostEqual(report["baseline"]["mrr"], 0.75)
        self.assertEqual(report["empty"]["ndcg@2"], 0.0)


class ReciprocalRankFusionReferenceTests(unittest.TestCase):
    def test_python_reference_matches_java_rrf_fixture(self) -> None:
        result = reciprocal_rank_fusion(
            [10, 20, 30],
            [20, 40, 10],
            candidate_depth=2,
            rrf_k=60,
            keyword_weight=1.0,
            semantic_weight=1.0,
            result_limit=10,
        )
        self.assertEqual(result, [20, 10, 40])

    def test_weighted_fusion_can_prefer_semantic_channel(self) -> None:
        result = reciprocal_rank_fusion(
            [1],
            [2],
            keyword_weight=0.1,
            semantic_weight=2.0,
            result_limit=1,
        )
        self.assertEqual(result, [2])

    def test_duplicate_ids_do_not_consume_candidate_rank(self) -> None:
        result = reciprocal_rank_fusion(
            [1, 1, 2],
            [2, 2, 3],
            candidate_depth=2,
            result_limit=10,
        )
        self.assertEqual(result, [2, 1, 3])


if __name__ == "__main__":
    unittest.main()
