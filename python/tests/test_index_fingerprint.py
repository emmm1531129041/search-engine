"""标准库测试：语料指纹必须对内容、主键和顺序敏感。"""

from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from index_fingerprint import (
    calculate_file_sha256,
    calculate_model_fingerprint,
    new_corpus_digest,
    normalize_readme,
    update_corpus_fingerprint,
)


def fingerprint(records: list[tuple[int, str]]) -> str:
    digest = new_corpus_digest()
    for repository_db_id, readme in records:
        update_corpus_fingerprint(digest, repository_db_id, readme)
    return digest.hexdigest()


class CorpusFingerprintTests(unittest.TestCase):
    def test_same_order_and_content_produce_same_fingerprint(self) -> None:
        records = [(1, "# Java\nSpring Boot"), (9, "Redis 与 MySQL")]
        self.assertEqual(
            fingerprint(records),
            "6bfa757807c5e633f6fb5ce54a2b70faf4c63ed0db331b3e878a91a7b76382ae",
        )
        self.assertEqual(fingerprint(records), fingerprint(records))

    def test_fingerprint_changes_when_id_content_or_order_changes(self) -> None:
        records = [(1, "# Java"), (9, "Redis")]
        baseline = fingerprint(records)
        self.assertNotEqual(baseline, fingerprint([(2, "# Java"), (9, "Redis")]))
        self.assertNotEqual(baseline, fingerprint([(1, "# Java 17"), (9, "Redis")]))
        self.assertNotEqual(baseline, fingerprint(list(reversed(records))))

    def test_readme_normalization_matches_ascii_whitespace_contract(self) -> None:
        self.assertEqual(normalize_readme("  Java\t\n Spring  Boot  "), "Java Spring Boot")
        self.assertEqual(normalize_readme(" \t\r\n "), "")

    def test_empty_readme_does_not_change_a_caller_managed_corpus(self) -> None:
        self.assertEqual(normalize_readme(" \t\n"), "")


class ArtifactFingerprintTests(unittest.TestCase):
    def test_model_fingerprint_changes_when_model_file_changes(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            model_path = Path(directory)
            weights = model_path / "model.safetensors"
            config = model_path / "config.json"
            config.write_text('{"hidden_size": 768}', encoding="utf-8")
            weights.write_bytes(b"weights-v1")

            first = calculate_model_fingerprint(model_path)
            self.assertEqual(first, calculate_model_fingerprint(model_path))

            weights.write_bytes(b"weights-v2")
            self.assertNotEqual(first, calculate_model_fingerprint(model_path))

    def test_model_fingerprint_ignores_runtime_lock_and_cache_files(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            model_path = Path(directory)
            (model_path / "config.json").write_text("{}", encoding="utf-8")
            baseline = calculate_model_fingerprint(model_path)

            (model_path / "download.lock").write_text("lock", encoding="utf-8")
            cache = model_path / "__pycache__"
            cache.mkdir()
            (cache / "module.pyc").write_bytes(b"cache")

            self.assertEqual(baseline, calculate_model_fingerprint(model_path))

    def test_file_checksum_is_stable_and_content_sensitive(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            artifact = Path(directory) / "index.bin"
            artifact.write_bytes(b"index-v1")
            first = calculate_file_sha256(artifact)
            self.assertEqual(first, calculate_file_sha256(artifact))
            artifact.write_bytes(b"index-v2")
            self.assertNotEqual(first, calculate_file_sha256(artifact))


if __name__ == "__main__":
    unittest.main()
