"""Compare keyword, semantic and RRF rankings against manually judged queries.

Input is JSONL. Each line contains:
{"query":"redis cache","relevance":{"101":3,"102":1},
 "keyword_ids":[101,200],"semantic_ids":[102,101]}
Relevance grades are integers: 0 = irrelevant, 1 = related, 2 = useful, 3 = highly relevant.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from retrieval_metrics import evaluate_runs, reciprocal_rank_fusion


def parse_arguments() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Evaluate hybrid repository retrieval quality.")
    parser.add_argument("--input", type=Path, required=True, help="Judged query JSONL file")
    parser.add_argument("--k", type=int, default=10, help="Metric cutoff")
    parser.add_argument("--candidate-depth", type=int, default=100)
    parser.add_argument("--rrf-k", type=int, default=60)
    parser.add_argument("--keyword-weight", type=float, default=1.0)
    parser.add_argument("--semantic-weight", type=float, default=1.0)
    parser.add_argument("--result-limit", type=int, default=100)
    return parser.parse_args()


def load_judgements(
    path: Path,
    *,
    candidate_depth: int,
    rrf_k: int,
    keyword_weight: float,
    semantic_weight: float,
    result_limit: int,
) -> tuple[dict[str, dict[int, int]], dict[str, dict[str, list[int]]]]:
    qrels: dict[str, dict[int, int]] = {}
    runs: dict[str, dict[str, list[int]]] = {
        "keyword": {},
        "semantic": {},
        "rrf": {},
    }
    with path.open("r", encoding="utf-8") as input_file:
        for line_number, line in enumerate(input_file, start=1):
            if not line.strip():
                continue
            try:
                row = json.loads(line)
                query = str(row["query"]).strip()
                if not query or query in qrels:
                    raise ValueError("query must be non-empty and unique")
                if row.get("semantic_available") is False:
                    raise ValueError("Python 语义服务不可用，不能评估双路融合")
                if row.get("corpus_consistent") is False:
                    raise ValueError("Java 与 Python 语料指纹不一致，不能评估双路融合")
                relevance = {int(key): int(value) for key, value in row["relevance"].items()}
                if any(grade < 0 or grade > 3 for grade in relevance.values()):
                    raise ValueError("relevance 等级必须在 0 到 3 之间")
                keyword_ids = [int(value) for value in row["keyword_ids"]]
                semantic_ids = [int(value) for value in row["semantic_ids"]]
                actual_rrf_ids = (
                    [int(value) for value in row["rrf_ids"]]
                    if "rrf_ids" in row
                    else None
                )
            except (KeyError, TypeError, ValueError, json.JSONDecodeError) as exception:
                raise ValueError(f"第 {line_number} 行数据格式错误: {exception}") from exception

            qrels[query] = relevance
            runs["keyword"][query] = keyword_ids
            runs["semantic"][query] = semantic_ids
            runs["rrf"][query] = reciprocal_rank_fusion(
                keyword_ids,
                semantic_ids,
                candidate_depth=candidate_depth,
                rrf_k=rrf_k,
                keyword_weight=keyword_weight,
                semantic_weight=semantic_weight,
                result_limit=result_limit,
            )
            if actual_rrf_ids is not None and actual_rrf_ids != runs["rrf"][query]:
                raise ValueError(
                    f"第 {line_number} 行 Java / Python RRF 结果不一致；"
                    "请检查 candidate-depth、rrf-k、权重和 result-limit 是否与 Java 配置相同"
                )
    if not qrels:
        raise ValueError("评测文件为空")
    return qrels, runs


def main() -> None:
    arguments = parse_arguments()
    qrels, runs = load_judgements(
        arguments.input,
        candidate_depth=arguments.candidate_depth,
        rrf_k=arguments.rrf_k,
        keyword_weight=arguments.keyword_weight,
        semantic_weight=arguments.semantic_weight,
        result_limit=arguments.result_limit,
    )
    report = evaluate_runs(qrels, runs, k=arguments.k)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
