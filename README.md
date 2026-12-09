# 🔎 Gitee 仓库 README 搜索引擎

> **搜的是仓库 README，不是源码。** 输入关键词或自然语言描述，查找内容相关的 Gitee 仓库。Java 负责数据同步、关键词检索与结果整合，Python / FAISS 负责语义检索。

`Java` · `Spring Boot` · `Python` · `FAISS` · `MySQL`

![检索流程：Java 倒排索引与 Python FAISS 双路召回，经 RRF 融合后查询仓库详情](docs/assets/search-flow.svg)

## ✨ 实现亮点

- 🔍 **关键词召回**：Java 倒排索引使用 BM25 排序，结合词项稀有度、词频饱和和文档长度归一化；通过有界 Top-K 堆控制候选结果内存。默认参数为 k1=1.2、b=0.75。
- 🧠 **语义召回**：Python / FAISS 根据 README Embedding 返回可配置深度的语义候选。
- 🧩 **结果融合**：使用加权 Reciprocal Rank Fusion（RRF）融合两路排名，不再强制取交集；只命中单一路的候选也能保留，关键词无命中时仍可执行语义检索。
- 🔄 **批量同步**：以 Gitee 仓库 ID 更新或新增数据，支持失败重试与断点续跑；同步到新增用户数据后，Java 倒排索引自动重建并热更新。FAISS 向量索引单独构建。

## 📂 源码入口

- [Java 混合检索与 RRF 融合](src/main/java/com/searchengine/index/IndexService.java)
- [RRF 排名融合实现](src/main/java/com/searchengine/index/ReciprocalRankFusion.java)
- [BM25 评分实现](src/main/java/com/searchengine/index/Bm25Scorer.java)
- [Python 向量索引构建](python/build_index.py)

## ⚙️ 环境变量配置

项目不在代码中保存本机模型路径或 MySQL 密码。首次运行前，在 PowerShell 中按实际环境设置：

```powershell
# Java 与 Python 共用的数据库账号配置；建议使用仅授予本项目所需权限的账号。
$env:DB_USERNAME = "你的 MySQL 用户名"
$env:DB_PASSWORD = "替换为本机数据库密码"
$env:MYSQL_USER = $env:DB_USERNAME
$env:MYSQL_PASSWORD = $env:DB_PASSWORD

# 模型与向量索引目录；可按实际存放位置修改。
$env:MODEL_PATH = "D:\models\text2vec-base-chinese"
$env:INDEX_DIR = "D:\search-engine-data\index"
```

如果使用其他数据库地址，可额外设置 `MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_DATABASE`。Java 数据库连接使用 `DB_USERNAME` 和 `DB_PASSWORD`；Python 建库脚本使用 `MYSQL_USER` 和 `MYSQL_PASSWORD`。环境变量只对当前 PowerShell 会话及其启动的子进程生效。

未设置模型和索引目录时，默认分别使用 `python/models/text2vec-base-chinese` 与 `python/data/index`。模型文件和生成的索引不应提交到 Git。

## 🚀 本地服务

- MySQL：`localhost:3306/search_engine`
- Python 语义服务：`http://localhost:8080`
- Java 搜索服务：`http://localhost:8081`
- 前端：`http://localhost:3000`

### Windows 一键启动与停止

在项目根目录的 PowerShell 中执行：

```powershell
.\start-all.ps1
.\stop-all.ps1
```

如果系统执行策略阻止脚本，可以仅对当前这次命令使用：

```powershell
powershell.exe -ExecutionPolicy Bypass -File .\start-all.ps1
powershell.exe -ExecutionPolicy Bypass -File .\stop-all.ps1
```

脚本会分别管理前端 3000、Python 8080 和 Java 8081 端口，运行日志保存在 `data/logs`。该脚本适用于 Windows；Linux 服务器应使用 systemd 或 Docker Compose，并使用 Nginx 托管前端构建产物。

## 🔄 批量同步 Gitee 用户

批量任务默认关闭，不会影响日常启动。先把 `config/gitee-users.example.txt` 复制为 `config/gitee-users.txt`，每行填写一个 Gitee 用户名或组织名。访问令牌只通过环境变量提供，不要写入代码或提交到 Git。

```powershell
$env:GITEE_ACCESS_TOKEN="替换成新令牌"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--gitee.batch.enabled=true"
```

任务按清单顺序单线程执行，默认限制 Gitee 请求频率；单用户失败会重试 3 次。每个成功用户立即记录到 `data/gitee-sync-progress.txt`，再次启动会跳过已完成用户。数据库写入按 Gitee `repositoryId` 更新或新增，因此重复执行不会产生重复仓库。

本轮存在新增用户时，任务结束会自动重建并热更新 Java 倒排索引。失败用户处理完后会使本次启动明确报错，可以修复网络或令牌后用相同命令继续。

## 📦 生成 Python 向量索引

数据库批量同步和 Java 索引完成后，再单独执行一次向量生成。当前 Python 版本使用带语料指纹、模型指纹和文件 SHA-256 的 manifest v2；Java 倒排索引升级到二进制格式 v4，新增文档长度统计以支持 BM25。旧版索引会被识别为不兼容，升级后需要重新构建 Java 倒排索引和 FAISS 向量索引。拥有 NVIDIA CUDA 环境时使用 GPU：

```powershell
.\python\.venv\Scripts\python.exe .\python\build_index.py --device cuda
```

没有 CUDA 时把 `cuda` 改为 `cpu`。构建脚本与 Python 服务读取相同的 `MODEL_PATH`、`INDEX_DIR` 环境变量。向量生成完成后重启 Python 服务，使它加载新的索引文件。新索引采用独立 generation 文件名，最后原子替换 manifest；构建失败时旧 manifest 仍指向上一代完整索引。不要手动混用不同 generation 的 FAISS 文件和 JSONL 映射文件。

### 索引一致性检查

Java 启动时会自动重建旧格式或损坏的倒排索引。Java 与 Python 每次双路检索前会比较同一批 README 的 SHA-256 语料指纹；指纹不一致或 Python 服务不可用时，系统会退回 BM25 关键词检索，不会融合两套不同语料的排名。Python 启动时还会校验模型文件指纹、索引文件摘要、映射文件摘要和 generation ID。

修改或同步数据库 README 后，应先重建 Java 倒排索引，再运行上面的 Python 向量构建命令，最后重启 Python 服务。两路索引不一致期间，BM25 关键词检索仍可用，但语义融合会暂时停用。

### 自动化测试

在项目根目录执行：

```powershell
# 不依赖 MySQL / Gitee 的 Java 单元测试
.\mvnw.cmd -Dtest=IndexServiceTests,ReciprocalRankFusionTests,Bm25ScorerTests,RepositoryIndexTopKTests,RepositoryIndexPersistenceTests,IndexStorageTests,RepositoryIndexFingerprintTests,StopwordServiceTests,RepositoryBatchSyncRunnerTests,RepositoryControllerTests,RepositorySearchResponseTests,SearchControllerTests,SearchEvaluationControllerTests test

# Python 语法检查与离线评测单元测试
python -m py_compile python/index_fingerprint.py python/search_config.py python/build_index.py python/search_server.py python/retrieval_metrics.py python/evaluate_retrieval.py python/collect_retrieval_candidates.py
python -m unittest discover -s python/tests -v
```

完整的 `mvnw test` 还会运行数据库和 Gitee 接口集成测试，需要先准备 MySQL 测试库并确保 Gitee 测试接口可访问。

### 检索质量评测

项目提供离线评测工具，支持 Precision@K、Recall@K、MRR、MAP 和 NDCG@K，并可对比 BM25 关键词、FAISS 语义及 RRF 融合三种排名。评测数据必须来自真实查询和人工相关性标注，不要用合成结果代替实际效果。

先把 `python/evaluation/queries.example.txt` 复制为 `python/evaluation/queries.txt`，再按你的 Gitee 数据集调整查询内容；每行一个真实用户可能输入的问题。然后仅在本机评测时启用诊断接口：

```powershell
$env:SEARCH_EVALUATION_ENABLED = "true"
```

重启 Java 服务后，使用采集脚本获取两路真实候选排名：

```powershell
python .\\python\\collect_retrieval_candidates.py --queries .\\python\\evaluation\\queries.txt --output .\\python\\evaluation\\judgements.jsonl
```

诊断接口默认关闭。它会返回候选 ID 和语料一致性状态，不返回仓库正文。不要在公网环境开启该接口。采集完成后，可以关闭环境变量并重启服务。

打开生成的 `judgements.jsonl`，逐条填写 `relevance` 字段。例如：

```json
{"query":"Redis 缓存","relevance":{"101":3,"205":1},"keyword_ids":[101,300,205],"semantic_ids":[205,101,420]}
```

相关性等级统一为：0 不相关、1 有一定关联、2 有用、3 高度相关。候选 ID 列表必须保留各检索通道的实际排名顺序。评测工具会拒绝语义服务不可用或两路语料指纹不一致的记录；还会将 Python 复算的 RRF 排名与 Java 实际输出逐条比对。若调整了 Java 的候选深度、RRF 常数、通道权重或结果上限，运行评测时必须传入相同的 `--candidate-depth`、`--rrf-k`、`--keyword-weight`、`--semantic-weight` 和 `--result-limit`。

```powershell
python .\\python\\evaluate_retrieval.py --input .\\python\\evaluation\\judgements.jsonl --k 10
```

评测结果用于判断 RRF 和后续排序调整是否真的改善了检索质量。没有真实标注数据之前，只能验证算法实现，不能宣称 Recall 或 NDCG 已经提升。

建议先用 20 个用户验证数据质量和耗时，再扩大到 100，最后扩大到 500；这一步是在已有模型上生成向量与 FAISS 索引，并不是从零训练语言模型。
