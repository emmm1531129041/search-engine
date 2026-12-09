"""从 MySQL 的 repository 表构建 README 语义向量索引。"""

from __future__ import annotations

import argparse
import json
import os
import uuid
from datetime import datetime, timezone
from pathlib import Path
from typing import Iterator, TextIO

import faiss
import numpy as np
import pymysql
import torch
from pymysql.cursors import SSCursor
from sentence_transformers import SentenceTransformer

from index_fingerprint import (
    CORPUS_FINGERPRINT_VERSION,
    EMBEDDING_PIPELINE_VERSION,
    MODEL_FINGERPRINT_VERSION,
    calculate_file_sha256,
    calculate_model_fingerprint,
    new_corpus_digest,
    normalize_readme,
    update_corpus_fingerprint,
)
from search_config import DEFAULT_INDEX_DIR, DEFAULT_MODEL_PATH

# 一并读取数据库主键和仓库信息，保证向量结果能够稳定关联回数据库。
README_QUERY = """
SELECT id, fullName, htmlUrl, readme, repositoryId
FROM repository
WHERE readme IS NOT NULL
  AND TRIM(readme) <> ''
ORDER BY id
"""


def parse_arguments() -> argparse.Namespace:
    """解析数据库、模型和批处理参数。"""
    parser = argparse.ArgumentParser(description="构建 repository README 的 FAISS 向量索引")
    parser.add_argument("--db-host", default=os.getenv("MYSQL_HOST", "127.0.0.1"))
    parser.add_argument("--db-port", type=int, default=int(os.getenv("MYSQL_PORT", "3306")))
    parser.add_argument("--db-name", default=os.getenv("MYSQL_DATABASE", "search_engine"))
    parser.add_argument("--db-user", default=os.getenv("MYSQL_USER", "root"))
    parser.add_argument("--db-password", default=os.getenv("MYSQL_PASSWORD", ""))
    parser.add_argument("--model-path", type=Path, default=DEFAULT_MODEL_PATH)
    parser.add_argument("--index-dir", type=Path, default=DEFAULT_INDEX_DIR)
    parser.add_argument("--fetch-size", type=int, default=128, help="每次从 MySQL 获取的记录数")
    parser.add_argument("--batch-size", type=int, default=32, help="模型单次编码的 README 数量")
    parser.add_argument(
        "--device",
        choices=("auto", "cpu", "cuda"),
        default="auto",
        help="模型运行设备；auto 会优先选择 CUDA",
    )
    return parser.parse_args()


def validate_arguments(arguments: argparse.Namespace) -> None:
    """在执行耗时任务前校验路径和批处理参数。"""
    if not arguments.model_path.is_dir():
        raise FileNotFoundError(f"本地模型目录不存在: {arguments.model_path}")
    if not (arguments.model_path / "config.json").is_file():
        raise FileNotFoundError(f"模型目录缺少 config.json: {arguments.model_path}")
    if arguments.fetch_size <= 0 or arguments.batch_size <= 0:
        raise ValueError("fetch-size 和 batch-size 必须大于 0")
    if arguments.device == "cuda" and not torch.cuda.is_available():
        raise RuntimeError("当前 PyTorch 不支持 CUDA，请先安装 CUDA 版本的 PyTorch")


def resolve_device(requested_device: str) -> str:
    """根据命令行设置和 PyTorch 能力选择实际运行设备。"""
    if requested_device == "auto":
        return "cuda" if torch.cuda.is_available() else "cpu"
    return requested_device


def open_database_connection(arguments: argparse.Namespace) -> pymysql.Connection:
    """创建使用服务端游标的 MySQL 连接。"""
    return pymysql.connect(
        host=arguments.db_host,
        port=arguments.db_port,
        user=arguments.db_user,
        password=arguments.db_password,
        database=arguments.db_name,
        charset="utf8mb4",
        cursorclass=SSCursor,
        autocommit=True,
        connect_timeout=10,
        read_timeout=120,
        write_timeout=120,
    )


def read_repository_batches(
    connection: pymysql.Connection, fetch_size: int
) -> Iterator[list[dict[str, object]]]:
    """流式读取包含 README 的仓库，并按指定大小产生批次。"""
    with connection.cursor() as cursor:
        cursor.execute(README_QUERY)
        while True:
            rows = cursor.fetchmany(fetch_size)
            if not rows:
                return

            records: list[dict[str, object]] = []
            for row in rows:
                raw_readme = str(row[3])
                readme = normalize_readme(raw_readme)
                if readme:
                    records.append(
                        {
                            "repository_db_id": int(row[0]),
                            "full_name": str(row[1]),
                            "html_url": str(row[2]),
                            "readme": readme,
                            "raw_readme": raw_readme,
                            "repository_id": int(row[4]) if row[4] is not None else None,
                        }
                    )
            if records:
                yield records


def encode_documents(
    model: SentenceTransformer, documents: list[str], batch_size: int
) -> np.ndarray:
    """生成已归一化的 float32 文档向量。"""
    vectors = model.encode(
        documents,
        batch_size=batch_size,
        show_progress_bar=False,
        convert_to_numpy=True,
        normalize_embeddings=True,
    )
    return np.ascontiguousarray(vectors, dtype=np.float32)


def write_document_mappings(
    output: TextIO, records: list[dict[str, object]], first_vector_id: int
) -> None:
    """逐行保存向量 ID、数据库主键和仓库信息的映射。"""
    for offset, record in enumerate(records):
        # README 只参与向量计算，不重复写入映射文件；最终结果由 Java 根据数据库主键查询。
        mapping = {
            "vector_id": first_vector_id + offset,
            "repository_db_id": record["repository_db_id"],
            "repository_id": record["repository_id"],
            "full_name": record["full_name"],
            "html_url": record["html_url"],
        }
        json.dump(mapping, output, ensure_ascii=False)
        output.write("\n")


def validate_persisted_index(
    index_path: Path, expected_document_count: int, expected_dimension: int
) -> None:
    """重新加载已落盘的 FAISS 索引并校验关键结构信息。"""
    serialized_index = np.frombuffer(index_path.read_bytes(), dtype=np.uint8)
    persisted_index = faiss.deserialize_index(serialized_index)
    if persisted_index.ntotal != expected_document_count:
        raise RuntimeError(
            "索引文档数量校验失败: "
            f"expected={expected_document_count}, actual={persisted_index.ntotal}"
        )
    if persisted_index.d != expected_dimension:
        raise RuntimeError(
            "索引向量维度校验失败: "
            f"expected={expected_dimension}, actual={persisted_index.d}"
        )


def build_vector_index(arguments: argparse.Namespace) -> dict[str, object]:
    """读取数据库、编码 README、构建索引并持久化到目标目录。"""
    arguments.index_dir.mkdir(parents=True, exist_ok=True)
    generation_id = uuid.uuid4().hex
    index_path = arguments.index_dir / f"repository_readme.{generation_id}.faiss"
    documents_path = arguments.index_dir / f"repository_readme_documents.{generation_id}.jsonl"
    metadata_path = arguments.index_dir / "repository_readme_metadata.json"
    temporary_index_path = index_path.with_suffix(index_path.suffix + ".tmp")
    temporary_documents_path = documents_path.with_suffix(documents_path.suffix + ".tmp")
    temporary_metadata_path = metadata_path.with_name(
        f".{metadata_path.name}.{generation_id}.tmp"
    )

    device = resolve_device(arguments.device)
    print(f"正在从本地目录加载模型: {arguments.model_path}")
    print(f"向量计算设备: {device}")
    model_fingerprint = calculate_model_fingerprint(arguments.model_path)
    model = SentenceTransformer(
        str(arguments.model_path),
        device=device,
        local_files_only=True,
    )

    vector_index: faiss.Index | None = None
    document_count = 0
    corpus_digest = new_corpus_digest()
    connection = open_database_connection(arguments)
    try:
        with temporary_documents_path.open("w", encoding="utf-8", newline="\n") as mapping_output:
            for records in read_repository_batches(connection, arguments.fetch_size):
                for record in records:
                    update_corpus_fingerprint(
                        corpus_digest,
                        int(record["repository_db_id"]),
                        str(record["raw_readme"]),
                    )
                documents = [str(record["readme"]) for record in records]
                vectors = encode_documents(model, documents, arguments.batch_size)
                if vector_index is None:
                    vector_index = faiss.IndexFlatIP(vectors.shape[1])
                vector_index.add(vectors)
                write_document_mappings(mapping_output, records, document_count)
                document_count += len(records)
                print(f"已处理 README 文档: {document_count}")
    finally:
        connection.close()

    if vector_index is None or document_count == 0:
        temporary_documents_path.unlink(missing_ok=True)
        raise RuntimeError("repository 表中没有可用于建立索引的非空 README")

    serialized_index = faiss.serialize_index(vector_index)
    temporary_index_path.write_bytes(serialized_index.tobytes())
    corpus_fingerprint = corpus_digest.hexdigest()
    metadata = {
        "manifest_version": 2,
        "generation_id": generation_id,
        "corpus_fingerprint_version": CORPUS_FINGERPRINT_VERSION,
        "corpus_fingerprint": corpus_fingerprint,
        "model_fingerprint_version": MODEL_FINGERPRINT_VERSION,
        "model_fingerprint": model_fingerprint,
        "embedding_pipeline_version": EMBEDDING_PIPELINE_VERSION,
        "model_path": str(arguments.model_path.resolve()),
        "index_file": index_path.name,
        "documents_file": documents_path.name,
        "index_sha256": calculate_file_sha256(temporary_index_path),
        "documents_sha256": calculate_file_sha256(temporary_documents_path),
        "mapping_key": "repository_db_id",
        "index_type": "IndexFlatIP",
        "similarity": "cosine",
        "normalized_vectors": True,
        "device": device,
        "dimension": vector_index.d,
        "document_count": document_count,
        "generated_at": datetime.now(timezone.utc).isoformat(),
    }
    temporary_metadata_path.write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )

    # 新一代工件使用独立文件名；最后原子替换 manifest，作为整代索引的提交点。
    # 构建或替换中途失败时，旧 manifest 仍指向完整的上一代索引。
    validate_persisted_index(temporary_index_path, document_count, vector_index.d)
    os.replace(temporary_index_path, index_path)
    os.replace(temporary_documents_path, documents_path)
    os.replace(temporary_metadata_path, metadata_path)
    return metadata


def main() -> None:
    """运行 README 向量索引构建流程。"""
    arguments = parse_arguments()
    validate_arguments(arguments)
    metadata = build_vector_index(arguments)
    print("向量索引构建完成")
    print(json.dumps(metadata, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
