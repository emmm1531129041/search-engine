"""Offline retrieval metrics and a Python reference implementation of RRF."""

from __future__ import annotations

import math
from collections.abc import Mapping, Sequence
from typing import TypeVar


DocumentId = TypeVar("DocumentId", int, str)


def _unique_prefix(items: Sequence[DocumentId], k: int) -> list[DocumentId]:
    if k < 1:
        raise ValueError("k must be greater than 0")
    unique: list[DocumentId] = []
    seen: set[DocumentId] = set()
    for item in items:
        if item not in seen:
            seen.add(item)
            unique.append(item)
            if len(unique) == k:
                break
    return unique


def precision_at_k(
    retrieved_ids: Sequence[DocumentId],
    relevant_ids: set[DocumentId],
    k: int,
) -> float:
    """Return P@k; missing result slots count as non-relevant."""
    top_k = _unique_prefix(retrieved_ids, k)
    hits = sum(document_id in relevant_ids for document_id in top_k)
    return hits / k


def recall_at_k(
    retrieved_ids: Sequence[DocumentId],
    relevant_ids: set[DocumentId],
    k: int,
) -> float:
    """Return the fraction of all relevant documents found in the top k."""
    if not relevant_ids:
        return 0.0
    top_k = _unique_prefix(retrieved_ids, k)
    return sum(document_id in relevant_ids for document_id in top_k) / len(relevant_ids)


def reciprocal_rank(
    retrieved_ids: Sequence[DocumentId],
    relevant_ids: set[DocumentId],
) -> float:
    """Return the reciprocal rank of the first relevant result."""
    seen: set[DocumentId] = set()
    rank = 0
    for document_id in retrieved_ids:
        if document_id in seen:
            continue
        seen.add(document_id)
        rank += 1
        if document_id in relevant_ids:
            return 1.0 / rank
    return 0.0


def average_precision(
    retrieved_ids: Sequence[DocumentId],
    relevant_ids: set[DocumentId],
) -> float:
    """Return average precision over the complete retrieved ranking."""
    if not relevant_ids:
        return 0.0
    seen: set[DocumentId] = set()
    hits = 0
    rank = 0
    precision_sum = 0.0
    for document_id in retrieved_ids:
        if document_id in seen:
            continue
        seen.add(document_id)
        rank += 1
        if document_id in relevant_ids:
            hits += 1
            precision_sum += hits / rank
    return precision_sum / len(relevant_ids)


def ndcg_at_k(
    retrieved_ids: Sequence[DocumentId],
    relevance: Mapping[DocumentId, int | float],
    k: int,
) -> float:
    """Return graded NDCG@k using exponential gain (2**relevance - 1)."""
    top_k = _unique_prefix(retrieved_ids, k)
    if any(grade < 0 for grade in relevance.values()):
        raise ValueError("relevance grades cannot be negative")

    def gain(grade: int | float) -> float:
        return (2.0**grade) - 1.0

    actual_dcg = sum(
        gain(relevance.get(document_id, 0)) / math.log2(rank + 1)
        for rank, document_id in enumerate(top_k, start=1)
    )
    ideal_grades = sorted(relevance.values(), reverse=True)[:k]
    ideal_dcg = sum(
        gain(grade) / math.log2(rank + 1)
        for rank, grade in enumerate(ideal_grades, start=1)
    )
    return actual_dcg / ideal_dcg if ideal_dcg else 0.0


def evaluate_query(
    retrieved_ids: Sequence[DocumentId],
    relevance: Mapping[DocumentId, int | float],
    k: int = 10,
) -> dict[str, float]:
    """Calculate a compact metric set for one judged query."""
    relevant_ids = {document_id for document_id, grade in relevance.items() if grade > 0}
    return {
        f"precision@{k}": precision_at_k(retrieved_ids, relevant_ids, k),
        f"recall@{k}": recall_at_k(retrieved_ids, relevant_ids, k),
        "mrr": reciprocal_rank(retrieved_ids, relevant_ids),
        "map": average_precision(retrieved_ids, relevant_ids),
        f"ndcg@{k}": ndcg_at_k(retrieved_ids, relevance, k),
    }


def evaluate_runs(
    qrels: Mapping[str, Mapping[DocumentId, int | float]],
    runs: Mapping[str, Mapping[str, Sequence[DocumentId]]],
    k: int = 10,
) -> dict[str, dict[str, float]]:
    """Macro-average metrics over queries with at least one judged relevant document."""
    if k < 1:
        raise ValueError("k must be greater than 0")
    valid_queries = [
        query for query, relevance in qrels.items()
        if any(grade > 0 for grade in relevance.values())
    ]
    if not valid_queries:
        raise ValueError("qrels must contain at least one relevant document")

    summary: dict[str, dict[str, float]] = {}
    for run_name, run in runs.items():
        per_query = [
            evaluate_query(run.get(query, []), qrels[query], k)
            for query in valid_queries
        ]
        metric_names = per_query[0].keys()
        summary[run_name] = {
            metric: sum(values[metric] for values in per_query) / len(per_query)
            for metric in metric_names
        }
    return summary


def reciprocal_rank_fusion(
    keyword_ids: Sequence[int],
    semantic_ids: Sequence[int],
    candidate_depth: int = 100,
    rrf_k: int = 60,
    keyword_weight: float = 1.0,
    semantic_weight: float = 1.0,
    result_limit: int = 100,
) -> list[int]:
    """Python reference RRF implementation matching Java ReciprocalRankFusion."""
    if candidate_depth < 1 or result_limit < 1 or rrf_k < 1:
        raise ValueError("candidate_depth, result_limit and rrf_k must be greater than 0")
    if (
        not math.isfinite(keyword_weight)
        or not math.isfinite(semantic_weight)
        or keyword_weight < 0
        or semantic_weight < 0
        or keyword_weight + semantic_weight <= 0
    ):
        raise ValueError("RRF weights must be finite, non-negative and not both zero")

    scores: dict[int, float] = {}
    keyword_ranks: dict[int, int] = {}
    semantic_ranks: dict[int, int] = {}

    for candidates, weight, ranks in (
        (keyword_ids, keyword_weight, keyword_ranks),
        (semantic_ids, semantic_weight, semantic_ranks),
    ):
        seen: set[int] = set()
        rank = 0
        for document_id in candidates:
            if document_id in seen:
                continue
            seen.add(document_id)
            rank += 1
            if rank > candidate_depth:
                break
            ranks[document_id] = rank
            scores[document_id] = scores.get(document_id, 0.0) + weight / (rrf_k + rank)

    def sort_key(document_id: int) -> tuple[float, int, int]:
        ranks = [
            rank for rank in (keyword_ranks.get(document_id), semantic_ranks.get(document_id))
            if rank is not None
        ]
        return (-scores[document_id], min(ranks), document_id)

    return sorted(scores, key=sort_key)[:result_limit]
