"""Tests for judged-query loading and cross-language RRF consistency checks."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from evaluate_retrieval import load_judgements


class EvaluationInputTests(unittest.TestCase):
    def write_row(self, row: dict[str, object]) -> Path:
        temporary_directory = tempfile.TemporaryDirectory()
        self.addCleanup(temporary_directory.cleanup)
        path = Path(temporary_directory.name) / "judgements.jsonl"
        path.write_text(json.dumps(row, ensure_ascii=False) + "\n", encoding="utf-8")
        return path

    def load(self, path: Path):
        return load_judgements(
            path,
            candidate_depth=100,
            rrf_k=60,
            keyword_weight=1.0,
            semantic_weight=1.0,
            result_limit=100,
        )

    @staticmethod
    def valid_row() -> dict[str, object]:
        return {
            "query": "Redis 缓存",
            "relevance": {"1": 3, "2": 1},
            "keyword_ids": [1, 3],
            "semantic_ids": [2, 1],
            "rrf_ids": [1, 2, 3],
            "corpus_consistent": True,
            "semantic_available": True,
        }

    def test_should_load_valid_judgements_and_candidate_runs(self) -> None:
        qrels, runs = self.load(self.write_row(self.valid_row()))
        self.assertEqual(qrels["Redis 缓存"], {1: 3, 2: 1})
        self.assertEqual(runs["keyword"]["Redis 缓存"], [1, 3])
        self.assertEqual(runs["semantic"]["Redis 缓存"], [2, 1])
        self.assertEqual(runs["rrf"]["Redis 缓存"], [1, 2, 3])

    def test_should_reject_java_python_rrf_mismatch(self) -> None:
        row = self.valid_row()
        row["rrf_ids"] = [3, 2, 1]
        with self.assertRaisesRegex(ValueError, "Java / Python RRF 结果不一致"):
            self.load(self.write_row(row))

    def test_should_reject_invalid_relevance_grade(self) -> None:
        row = self.valid_row()
        row["relevance"] = {"1": 4}
        with self.assertRaisesRegex(ValueError, "0 到 3"):
            self.load(self.write_row(row))

    def test_should_reject_unavailable_or_inconsistent_channels(self) -> None:
        row = self.valid_row()
        row["semantic_available"] = False
        with self.assertRaisesRegex(ValueError, "语义服务不可用"):
            self.load(self.write_row(row))

        row = self.valid_row()
        row["corpus_consistent"] = False
        with self.assertRaisesRegex(ValueError, "语料指纹不一致"):
            self.load(self.write_row(row))


if __name__ == "__main__":
    unittest.main()
