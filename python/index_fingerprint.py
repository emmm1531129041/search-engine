"""用于验证 README 语料、模型和索引工件身份的指纹工具。"""

from __future__ import annotations

import hashlib
import re
import struct
from pathlib import Path
from typing import BinaryIO


CORPUS_FINGERPRINT_VERSION = 1
MODEL_FINGERPRINT_VERSION = 1
EMBEDDING_PIPELINE_VERSION = "sentence-transformers-normalized-mean-pooling-v1"

# Java 端使用相同的 UTF-8 前缀和 big-endian 字段编码。
CORPUS_FINGERPRINT_PREFIX = b"repository-readme-corpus-v1\\0"
MODEL_FINGERPRINT_PREFIX = b"sentence-transformer-model-v1\\0"
ASCII_WHITESPACE_PATTERN = re.compile(r"[ \\t\\n\\r\\f\\v]+")


def new_corpus_digest():
    """创建带算法版本前缀的 SHA-256 语料摘要。"""
    digest = hashlib.sha256()
    digest.update(CORPUS_FINGERPRINT_PREFIX)
    return digest


def normalize_readme(readme: str) -> str:
    """压缩 ASCII 空白字符；该规则与 Java 端的空文档判断保持一致。"""
    return ASCII_WHITESPACE_PATTERN.sub(" ", readme).strip(" \\t\\n\\r\\f\\v")


def update_corpus_fingerprint(digest, repository_db_id: int, raw_readme: str) -> None:
    """按数据库主键、UTF-8 字节长度和原始 README 内容更新摘要。"""
    content = raw_readme.encode("utf-8")
    digest.update(struct.pack(">q", int(repository_db_id)))
    digest.update(struct.pack(">Q", len(content)))
    digest.update(content)


def calculate_file_sha256(path: Path) -> str:
    """分块计算文件 SHA-256，避免将整个工件读入内存。"""
    digest = hashlib.sha256()
    with path.open("rb") as input_file:
        while chunk := input_file.read(1024 * 1024):
            digest.update(chunk)
    return digest.hexdigest()


def calculate_model_fingerprint(model_path: Path) -> str:
    """对模型目录内的文件名和内容计算稳定指纹。"""
    root = model_path.resolve()
    if not root.is_dir():
        raise FileNotFoundError(f"本地模型目录不存在: {root}")

    excluded_directories = {".git", "__pycache__"}
    excluded_suffixes = {".lock", ".tmp", ".pyc"}
    files = sorted(
        path
        for path in root.rglob("*")
        if path.is_file()
        and not any(part in excluded_directories for part in path.relative_to(root).parts)
        and path.suffix.lower() not in excluded_suffixes
    )
    if not files:
        raise ValueError(f"模型目录中没有可参与指纹计算的文件: {root}")

    digest = hashlib.sha256()
    digest.update(MODEL_FINGERPRINT_PREFIX)
    pipeline = EMBEDDING_PIPELINE_VERSION.encode("utf-8")
    digest.update(struct.pack(">I", len(pipeline)))
    digest.update(pipeline)

    for path in files:
        relative_path = path.relative_to(root).as_posix().encode("utf-8")
        digest.update(struct.pack(">I", len(relative_path)))
        digest.update(relative_path)
        digest.update(struct.pack(">Q", path.stat().st_size))
        with path.open("rb") as input_file:
            while chunk := input_file.read(1024 * 1024):
                digest.update(chunk)

    return digest.hexdigest()
