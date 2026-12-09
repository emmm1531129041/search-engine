"""共享模型与索引目录配置，供索引构建脚本和搜索服务使用。"""

from __future__ import annotations

import os
from pathlib import Path


PYTHON_ROOT = Path(__file__).resolve().parent
DEFAULT_MODEL_PATH = Path(
    os.getenv("MODEL_PATH", str(PYTHON_ROOT / "models" / "text2vec-base-chinese"))
).expanduser()
DEFAULT_INDEX_DIR = Path(
    os.getenv("INDEX_DIR", str(PYTHON_ROOT / "data" / "index"))
).expanduser()
