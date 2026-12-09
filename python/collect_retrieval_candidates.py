"""Collect actual keyword and semantic candidate rankings for manual relevance judging."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen


def parse_arguments() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Collect BM25 and FAISS candidate IDs from the local Java evaluation endpoint."
    )
    parser.add_argument("--queries", type=Path, required=True, help="UTF-8 file with one query per line")
    parser.add_argument("--output", type=Path, required=True, help="Output JSONL file to annotate")
    parser.add_argument("--base-url", default="http://localhost:8081")
    parser.add_argument("--timeout", type=float, default=30.0)
    return parser.parse_args()


def collect_query(base_url: str, query: str, timeout: float) -> dict[str, object]:
    url = (
        base_url.rstrip("/")
        + "/search/evaluation/candidates?"
        + urlencode({"query": query})
    )
    request = Request(url, headers={"Accept": "application/json"})
    try:
        with urlopen(request, timeout=timeout) as response:
            payload = json.loads(response.read().decode("utf-8"))
    except (HTTPError, URLError, TimeoutError) as exception:
        raise RuntimeError(f"查询失败: {query!r}: {exception}") from exception

    return {
        "query": query,
        "relevance": {},
        "keyword_ids": payload.get("keywordCandidateIds", []),
        "semantic_ids": payload.get("semanticCandidateIds", []),
        "rrf_ids": payload.get("fusedCandidateIds", []),
        "corpus_consistent": bool(payload.get("corpusConsistent", False)),
        "semantic_available": bool(payload.get("semanticAvailable", False)),
        "candidate_depth": int(payload.get("candidateDepth", 0)),
    }


def main() -> None:
    arguments = parse_arguments()
    queries = [
        line.strip()
        for line in arguments.queries.read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]
    if not queries:
        raise ValueError("查询文件中没有有效查询")
    if len(set(queries)) != len(queries):
        raise ValueError("查询文件中包含重复查询，请先去重")

    arguments.output.parent.mkdir(parents=True, exist_ok=True)
    with arguments.output.open("w", encoding="utf-8", newline="\n") as output_file:
        for index, query in enumerate(queries, start=1):
            row = collect_query(arguments.base_url, query, arguments.timeout)
            json.dump(row, output_file, ensure_ascii=False)
            output_file.write("\n")
            print(f"[{index}/{len(queries)}] 已采集: {query}")

    print(f"候选结果已写入: {arguments.output}")
    print("下一步请人工填写每行 relevance 字段，再运行 evaluate_retrieval.py。")


if __name__ == "__main__":
    main()
