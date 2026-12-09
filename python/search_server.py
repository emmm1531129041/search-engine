"""在本机 8080 端口提供 README 文档语义搜索 HTTP 服务。"""

from __future__ import annotations

import json
import os
import re
import threading
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Iterator

import faiss
import numpy as np
import uvicorn
from fastapi import FastAPI, HTTPException, Query, Request, Response
from pydantic import BaseModel, Field
from sentence_transformers import SentenceTransformer

from index_fingerprint import (
    CORPUS_FINGERPRINT_VERSION,
    EMBEDDING_PIPELINE_VERSION,
    MODEL_FINGERPRINT_VERSION,
    calculate_file_sha256,
    calculate_model_fingerprint,
)
from search_config import DEFAULT_INDEX_DIR, DEFAULT_MODEL_PATH


MAX_QUERY_LENGTH = 512


class SearchRequest(BaseModel):
    """文档搜索请求。"""

    query: str = Field(min_length=1, max_length=MAX_QUERY_LENGTH, description="用于语义搜索的输入词或语句")
    top_k: int = Field(default=5, ge=1, le=100, description="最多返回的文档数量")


class SearchHit(BaseModel):
    """单条文档搜索结果。"""

    vector_id: int = Field(description="文档在 FAISS 索引中的顺序编号")
    repository_db_id: int = Field(description="repository 表的稳定主键")
    repository_id: int | None = Field(description="Gitee 仓库唯一标识")
    full_name: str = Field(description="仓库完整名称")
    html_url: str = Field(description="仓库网页地址")
    score: float = Field(description="查询与 README 的余弦相似度")
    readme: str | None = Field(default=None, description="兼容旧索引的 README 文档")


class SearchResponse(BaseModel):
    """文档搜索响应。"""

    query: str
    total: int
    results: list[SearchHit]


class HealthResponse(BaseModel):
    """服务健康检查响应。"""

    status: str
    document_count: int
    dimension: int
    model_path: str
    index_path: str
    corpus_fingerprint: str
    model_fingerprint: str


class SemanticSearchHit(BaseModel):
    """提供给 Java 服务的精简语义搜索结果。"""

    id: int = Field(description="repository 表的数据库主键")
    score: float = Field(description="语义相似度分数")


class DocumentSearchEngine:
    """一次加载模型和索引，并在内存中执行文档向量搜索。"""

    def __init__(self, model_path: Path, index_dir: Path) -> None:
        """加载本地模型、FAISS 索引和文档映射。"""
        self.model_path = model_path.resolve()
        self.index_dir = index_dir.resolve()
        self.metadata = self._load_metadata()
        self._validate_manifest()
        self.index = self._load_index()
        self.documents = self._load_documents()
        self._validate_index_files()
        self.model_fingerprint = calculate_model_fingerprint(self.model_path)
        if self.model_fingerprint != str(self.metadata["model_fingerprint"]):
            raise ValueError(
                "当前模型文件与构建 FAISS 索引时使用的模型不一致；请使用原模型或重新构建索引"
            )
        self.model = SentenceTransformer(
            str(self.model_path),
            device=os.getenv("SEARCH_DEVICE", "cpu"),
            local_files_only=True,
        )
        self._search_lock = threading.Lock()

    @property
    def index_path(self) -> Path:
        """获取 FAISS 索引文件路径。"""
        return self.index_dir / str(self.metadata["index_file"])

    @property
    def documents_path(self) -> Path:
        """获取 README 文档映射文件路径。"""
        return self.index_dir / str(self.metadata["documents_file"])

    def search(self, query: str, top_k: int) -> SearchResponse:
        """将查询转换为向量并返回相似度最高的 README 文档。"""
        normalized_query = " ".join(query.split())
        if not normalized_query:
            raise ValueError("查询内容不能为空")
        if len(normalized_query) > MAX_QUERY_LENGTH:
            raise ValueError(f"查询内容不能超过 {MAX_QUERY_LENGTH} 个字符")

        result_count = min(top_k, self.index.ntotal)
        with self._search_lock:
            query_vector = self.model.encode(
                [normalized_query],
                show_progress_bar=False,
                convert_to_numpy=True,
                normalize_embeddings=True,
            )
            query_vector = np.ascontiguousarray(query_vector, dtype=np.float32)
            if query_vector.shape[1] != self.index.d:
                raise RuntimeError(
                    f"查询向量维度与索引不一致: query={query_vector.shape[1]}, index={self.index.d}"
                )
            scores, vector_ids = self.index.search(query_vector, result_count)

        results: list[SearchHit] = []
        for score, vector_id in zip(scores[0], vector_ids[0]):
            if vector_id < 0:
                continue
            document = self.documents[int(vector_id)]
            results.append(
                SearchHit(
                    vector_id=int(vector_id),
                    repository_db_id=int(document["repository_db_id"]),
                    repository_id=(
                        int(document["repository_id"])
                        if document.get("repository_id") is not None
                        else None
                    ),
                    full_name=str(document["full_name"]),
                    html_url=str(document["html_url"]),
                    score=float(score),
                    readme=(str(document["readme"]) if document.get("readme") is not None else None),
                )
            )
        return SearchResponse(query=normalized_query, total=len(results), results=results)

    def _load_metadata(self) -> dict[str, object]:
        """读取向量索引元数据。"""
        metadata_path = self.index_dir / "repository_readme_metadata.json"
        if not metadata_path.is_file():
            raise FileNotFoundError(f"索引元数据不存在: {metadata_path}")
        return json.loads(metadata_path.read_text(encoding="utf-8"))

    def _validate_manifest(self) -> None:
        """校验 manifest 版本、文件名、指纹和工件摘要。"""
        if self.metadata.get("manifest_version") != 2:
            raise ValueError("FAISS 索引 manifest 版本过旧或不受支持，请重新构建向量索引")
        if self.metadata.get("corpus_fingerprint_version") != CORPUS_FINGERPRINT_VERSION:
            raise ValueError("README 语料指纹算法版本不受支持，请重新构建向量索引")
        if self.metadata.get("model_fingerprint_version") != MODEL_FINGERPRINT_VERSION:
            raise ValueError("Embedding 模型指纹算法版本不受支持，请重新构建向量索引")
        if self.metadata.get("embedding_pipeline_version") != EMBEDDING_PIPELINE_VERSION:
            raise ValueError("Embedding 推理流程版本不一致，请重新构建向量索引")
        if self.metadata.get("index_type") != "IndexFlatIP":
            raise ValueError("当前 FAISS 索引类型不受支持")
        if self.metadata.get("similarity") != "cosine" or self.metadata.get("normalized_vectors") is not True:
            raise ValueError("FAISS 索引相似度配置不兼容")

        generation_id = self.metadata.get("generation_id")
        if not isinstance(generation_id, str) or re.fullmatch(r"[0-9a-f]{32}", generation_id) is None:
            raise ValueError("manifest 中的 generation_id 非法")

        for field_name in ("index_file", "documents_file"):
            file_name = self.metadata.get(field_name)
            if not isinstance(file_name, str) or Path(file_name).name != file_name:
                raise ValueError(f"manifest 中的 {field_name} 文件名非法")

        expected_index_file = f"repository_readme.{generation_id}.faiss"
        expected_documents_file = f"repository_readme_documents.{generation_id}.jsonl"
        if self.metadata.get("index_file") != expected_index_file:
            raise ValueError("manifest 的 FAISS 文件与 generation_id 不匹配")
        if self.metadata.get("documents_file") != expected_documents_file:
            raise ValueError("manifest 的文档映射文件与 generation_id 不匹配")

        for field_name in ("corpus_fingerprint", "model_fingerprint", "index_sha256", "documents_sha256"):
            value = self.metadata.get(field_name)
            if not isinstance(value, str) or len(value) != 64:
                raise ValueError(f"manifest 中的 {field_name} 缺失或格式非法")
            try:
                int(value, 16)
            except ValueError as exception:
                raise ValueError(f"manifest 中的 {field_name} 不是有效 SHA-256") from exception

        if calculate_file_sha256(self.index_path) != self.metadata["index_sha256"]:
            raise ValueError("FAISS 索引文件 SHA-256 校验失败")
        if calculate_file_sha256(self.documents_path) != self.metadata["documents_sha256"]:
            raise ValueError("FAISS 文档映射文件 SHA-256 校验失败")

    def _load_index(self) -> faiss.Index:
        """通过 Python 字节接口加载索引，以兼容 Windows 中文路径。"""
        if not self.index_path.is_file():
            raise FileNotFoundError(f"FAISS 索引不存在: {self.index_path}")
        serialized_index = np.frombuffer(self.index_path.read_bytes(), dtype=np.uint8)
        return faiss.deserialize_index(serialized_index)

    def _load_documents(self) -> list[dict[str, object]]:
        """将向量 ID 对应的仓库信息一次加载到内存。"""
        if not self.documents_path.is_file():
            raise FileNotFoundError(f"README 映射文件不存在: {self.documents_path}")

        documents: list[dict[str, object] | None] = [None] * self.index.ntotal
        for record in self._read_json_lines(self.documents_path):
            vector_id = int(record["vector_id"])
            if vector_id < 0 or vector_id >= len(documents):
                raise ValueError(f"README 映射包含非法 vector_id: {vector_id}")
            if documents[vector_id] is not None:
                raise ValueError(f"README 映射包含重复 vector_id: {vector_id}")
            required_fields = {"repository_db_id", "full_name", "html_url"}
            if not required_fields.issubset(record):
                raise ValueError(f"vector_id={vector_id} 的仓库映射字段不完整")
            documents[vector_id] = record

        if any(document is None for document in documents):
            raise ValueError("README 映射文件缺少部分向量文档")
        return [document for document in documents if document is not None]

    def _validate_index_files(self) -> None:
        """校验元数据、索引和文档映射是否一致。"""
        metadata_count = int(self.metadata["document_count"])
        metadata_dimension = int(self.metadata["dimension"])
        if metadata_count != self.index.ntotal or metadata_count != len(self.documents):
            raise ValueError(
                "索引文档数量不一致: "
                f"metadata={metadata_count}, faiss={self.index.ntotal}, documents={len(self.documents)}"
            )
        if metadata_dimension != self.index.d:
            raise ValueError(
                f"索引维度不一致: metadata={metadata_dimension}, faiss={self.index.d}"
            )
        if not str(self.metadata["corpus_fingerprint"]):
            raise ValueError("manifest 缺少 README 语料指纹")

    @staticmethod
    def _read_json_lines(path: Path) -> Iterator[dict[str, object]]:
        """逐行读取 JSONL 文档映射。"""
        with path.open("r", encoding="utf-8") as input_file:
            for line_number, line in enumerate(input_file, start=1):
                if line.strip():
                    try:
                        yield json.loads(line)
                    except json.JSONDecodeError as exception:
                        raise ValueError(f"JSONL 第 {line_number} 行格式错误") from exception


@asynccontextmanager
async def lifespan(application: FastAPI):
    """服务启动时一次加载搜索引擎，关闭时释放引用。"""
    application.state.search_engine = DocumentSearchEngine(
        model_path=Path(os.getenv("MODEL_PATH", str(DEFAULT_MODEL_PATH))),
        index_dir=Path(os.getenv("INDEX_DIR", str(DEFAULT_INDEX_DIR))),
    )
    yield
    application.state.search_engine = None


app = FastAPI(
    title="Repository README Semantic Search",
    description="使用 text2vec-base-chinese 和 FAISS 查询 README 文档。",
    version="1.1.0",
    lifespan=lifespan,
)


def get_search_engine(request: Request) -> DocumentSearchEngine:
    """从应用状态获取已经加载的搜索引擎。"""
    return request.app.state.search_engine


@app.get("/", response_model=list[SemanticSearchHit])
def search_for_java(
    request: Request,
    response: Response,
    q: str = Query(min_length=1, max_length=MAX_QUERY_LENGTH, description="Java 服务传入的搜索关键词"),
    top_k: int = Query(default=100, ge=1, le=1_000, description="参与混合检索的语义候选数量"),
) -> list[SemanticSearchHit]:
    """按照语义相关度返回指定数量的候选，并通过响应头暴露索引身份。"""
    try:
        engine = get_search_engine(request)
        response.headers["X-Index-Corpus-Fingerprint"] = str(engine.metadata["corpus_fingerprint"])
        response.headers["X-Index-Model-Fingerprint"] = engine.model_fingerprint
        search_response = engine.search(q, top_k)
        return [
            SemanticSearchHit(id=result.repository_db_id, score=result.score)
            for result in search_response.results
        ]
    except ValueError as exception:
        raise HTTPException(status_code=422, detail=str(exception)) from exception


@app.get("/health", response_model=HealthResponse)
def health(request: Request) -> HealthResponse:
    """检查模型和向量索引是否已经加载。"""
    engine = get_search_engine(request)
    return HealthResponse(
        status="ok",
        document_count=engine.index.ntotal,
        dimension=engine.index.d,
        model_path=str(engine.model_path),
        index_path=str(engine.index_path),
        corpus_fingerprint=str(engine.metadata["corpus_fingerprint"]),
        model_fingerprint=engine.model_fingerprint,
    )


@app.post("/search", response_model=SearchResponse)
def search_documents(request_body: SearchRequest, request: Request) -> SearchResponse:
    """通过 JSON 请求体执行 README 文档语义搜索。"""
    try:
        return get_search_engine(request).search(request_body.query, request_body.top_k)
    except ValueError as exception:
        raise HTTPException(status_code=422, detail=str(exception)) from exception


@app.get("/search", response_model=SearchResponse)
def search_documents_by_query(
    request: Request,
    query: str = Query(min_length=1, max_length=MAX_QUERY_LENGTH, description="用于语义搜索的输入词或语句"),
    top_k: int = Query(default=5, ge=1, le=100),
) -> SearchResponse:
    """通过 URL 查询参数执行 README 文档语义搜索。"""
    try:
        return get_search_engine(request).search(query, top_k)
    except ValueError as exception:
        raise HTTPException(status_code=422, detail=str(exception)) from exception


if __name__ == "__main__":
    uvicorn.run(app, host="127.0.0.1", port=8080)
