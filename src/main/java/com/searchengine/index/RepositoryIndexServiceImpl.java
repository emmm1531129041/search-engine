package com.searchengine.index;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.huaban.analysis.jieba.JiebaSegmenter;
import com.huaban.analysis.jieba.SegToken;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 基于结巴分词和内存倒排表的仓库 README 索引实现。
 */
@Service
public class RepositoryIndexServiceImpl implements RepositoryIndexService {

    /** 索引文件标识，用于拒绝加载不兼容文件。 */
    private static final int INDEX_MAGIC = 0x53454958;

    /** 当前二进制索引格式版本。 */
    private static final int INDEX_VERSION = 4;

    /** 防止损坏文件声明过大的集合长度。 */
    private static final int MAX_COLLECTION_SIZE = 10_000_000;

    /** 重建索引时每批读取的 README 数量，避免一次性加载全部正文。 */
    private static final int REBUILD_BATCH_SIZE = 500;

    /** 特殊字符清洗规则，只保留 Unicode 字母和数字。 */
    private static final Pattern SPECIAL_CHARACTER_PATTERN = Pattern.compile("[^\\p{L}\\p{N}]+");

    /** 仓库表数据访问接口。 */
    private final RepositoryMapper repositoryMapper;

    /** 索引文件配置。 */
    private final RepositoryIndexProperties properties;

    /** 停用词过滤服务。 */
    private final StopwordService stopwordService;

    /** 每个线程独立使用分词器，避免并发查询共享可变状态。 */
    private final ThreadLocal<JiebaSegmenter> segmenter = ThreadLocal.withInitial(JiebaSegmenter::new);

    /** 当前只读索引及其元数据作为一个快照发布，避免并发读取到不同版本。 */
    private volatile IndexSnapshot inMemorySnapshot = new IndexSnapshot(Map.of(), 0, "", Map.of(), 0.0);

    /**
     * 创建仓库倒排索引服务。
     *
     * @param repositoryMapper 仓库表数据访问接口
     * @param properties 索引文件配置
     * @param stopwordService 停用词过滤服务
     */
    public RepositoryIndexServiceImpl(
            RepositoryMapper repositoryMapper,
            RepositoryIndexProperties properties,
            StopwordService stopwordService) {
        Bm25Scorer.validateParameters(properties.getBm25K1(), properties.getBm25B());
        this.repositoryMapper = repositoryMapper;
        this.properties = properties;
        this.stopwordService = stopwordService;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized int rebuildIndex() {
        // 按主键升序进行 keyset pagination，避免一次性把全部 README 正文加载到内存。
        // 每个文档先统计自身词频，再追加到对应倒排链；由于主键递增，Posting 天然有序。
        Map<String, List<Posting>> mutableIndex = new HashMap<>();
        Map<Long, Integer> documentLengths = new HashMap<>();
        MessageDigest corpusDigest = RepositoryCorpusFingerprint.newDigest();
        Long lastDocumentId = null;
        int indexedDocumentCount = 0;
        long totalDocumentLength = 0;

        while (true) {
            var query = Wrappers.<RepositoryEntity>lambdaQuery()
                    .select(RepositoryEntity::getId, RepositoryEntity::getReadme)
                    .isNotNull(RepositoryEntity::getReadme);
            if (lastDocumentId != null) {
                query.gt(RepositoryEntity::getId, lastDocumentId);
            }

            List<RepositoryEntity> batch = repositoryMapper.selectList(
                    query.orderByAsc(RepositoryEntity::getId)
                            .last("LIMIT " + REBUILD_BATCH_SIZE));
            if (batch.isEmpty()) {
                break;
            }

            for (RepositoryEntity repository : batch) {
                Long documentId = repository.getId();
                if (documentId == null) {
                    throw new IllegalStateException("仓库记录缺少数据库主键，无法构建倒排索引");
                }
                lastDocumentId = documentId;
                String readme = repository.getReadme();
                if (!hasCorpusContent(readme)) {
                    continue;
                }

                RepositoryCorpusFingerprint.update(corpusDigest, documentId, readme);
                List<String> terms = tokenize(readme);
                documentLengths.put(documentId, terms.size());
                totalDocumentLength += terms.size();

                Map<String, Integer> documentFrequencies = new HashMap<>();
                for (String term : terms) {
                    documentFrequencies.merge(term, 1, Integer::sum);
                }
                documentFrequencies.forEach((term, frequency) ->
                        mutableIndex.computeIfAbsent(term, ignored -> new ArrayList<>())
                                .add(new Posting(documentId, frequency)));
                indexedDocumentCount++;
            }
        }

        Map<String, List<Posting>> newIndex = freezeIndex(mutableIndex);
        String corpusFingerprint = RepositoryCorpusFingerprint.finish(corpusDigest);
        double averageDocumentLength = indexedDocumentCount == 0
                ? 0.0
                : totalDocumentLength / (double) indexedDocumentCount;
        Map<Long, Integer> immutableDocumentLengths = Collections.unmodifiableMap(documentLengths);
        // 先完整写入文件，成功后再一次性发布索引、文档长度和语料元数据快照。
        writeIndex(newIndex, indexedDocumentCount, corpusFingerprint, documentLengths);
        inMemorySnapshot = new IndexSnapshot(
                newIndex, indexedDocumentCount, corpusFingerprint,
                immutableDocumentLengths, averageDocumentLength);
        return indexedDocumentCount;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void loadIndex() {
        Path indexPath = resolveIndexPath();
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(
                Files.newInputStream(indexPath), validatedBufferSize()))) {
            validateFileHeader(input);
            int documentCount = input.readInt();
            String corpusFingerprint = input.readUTF();
            if (documentCount < 0 || !corpusFingerprint.matches("[0-9a-f]{64}")) {
                throw new IOException("索引语料元数据非法");
            }

            int documentLengthCount = readCollectionSize(input, "文档长度数量");
            if (documentLengthCount != documentCount) {
                throw new IOException("文档长度数量与索引文档数量不一致");
            }
            Map<Long, Integer> documentLengths =
                    new HashMap<>(hashMapCapacity(documentLengthCount));
            long totalDocumentLength = 0;
            for (int documentIndex = 0; documentIndex < documentLengthCount; documentIndex++) {
                long documentId = input.readLong();
                int documentLength = input.readInt();
                if (documentLength < 0 || documentLengths.putIfAbsent(documentId, documentLength) != null) {
                    throw new IOException("索引文件中的文档长度记录非法或重复");
                }
                totalDocumentLength += documentLength;
            }
            double averageDocumentLength = documentCount == 0
                    ? 0.0
                    : totalDocumentLength / (double) documentCount;

            int termCount = readCollectionSize(input, "词项数量");
            Map<String, List<Posting>> loadedIndex = new HashMap<>(hashMapCapacity(termCount));
            for (int termIndex = 0; termIndex < termCount; termIndex++) {
                String term = input.readUTF();
                int postingCount = readCollectionSize(input, "倒排记录数量");
                List<Posting> postings = new ArrayList<>(postingCount);
                for (int postingIndex = 0; postingIndex < postingCount; postingIndex++) {
                    postings.add(new Posting(input.readLong(), input.readInt()));
                }
                loadedIndex.put(term, Collections.unmodifiableList(postings));
            }
            if (input.read() != -1) {
                throw new IOException("索引文件包含未识别的尾部数据");
            }
            inMemorySnapshot = new IndexSnapshot(
                    Collections.unmodifiableMap(loadedIndex),
                    documentCount,
                    corpusFingerprint,
                    Collections.unmodifiableMap(documentLengths),
                    averageDocumentLength);
        } catch (IOException exception) {
            throw new UncheckedIOException("读取仓库倒排索引失败: " + indexPath, exception);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<RepositorySearchResult> search(String query) {
        return searchWithMetadata(query).results();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RepositoryIndexSearchResponse searchWithMetadata(String query, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("关键词检索结果数量必须大于 0");
        }

        IndexSnapshot snapshot = inMemorySnapshot;
        if (!StringUtils.hasText(query)) {
            return new RepositoryIndexSearchResponse(List.of(), snapshot.corpusFingerprint());
        }

        Set<String> queryTerms = new LinkedHashSet<>(tokenize(query));
        PriorityQueue<PostingCursor> mergeQueue = new PriorityQueue<>(
                Comparator.comparingLong(cursor -> cursor.current().documentId()));

        for (String term : queryTerms) {
            List<Posting> postings = snapshot.index().get(term);
            if (postings != null && !postings.isEmpty()) {
                double inverseDocumentFrequency = Bm25Scorer.inverseDocumentFrequency(
                        snapshot.documentCount(), postings.size());
                mergeQueue.offer(new PostingCursor(postings, inverseDocumentFrequency));
            }
        }

        List<RepositorySearchResult> results = mergePostings(mergeQueue, limit, snapshot);
        return new RepositoryIndexSearchResponse(results, snapshot.corpusFingerprint());
    }

    /**
     * 使用优先队列对多个按文档 ID 排序的倒排链进行多路归并。
     *
     * @param mergeQueue 每个倒排链的游标队列
     * @return 已合并的文档词频结果
     */
    private List<RepositorySearchResult> mergePostings(
            PriorityQueue<PostingCursor> mergeQueue,
            int resultLimit,
            IndexSnapshot snapshot) {
        // 有界收集器只保留当前排名最高的 Top-N 条结果。
        RepositorySearchResultTopK topResults = new RepositorySearchResultTopK(resultLimit);

        while (!mergeQueue.isEmpty()) {
            long documentId = mergeQueue.peek().current().documentId();
            int matchedTermCount = 0;
            int documentLength = snapshot.documentLengths().getOrDefault(documentId, 0);
            double totalScore = 0.0;

            while (!mergeQueue.isEmpty() && mergeQueue.peek().current().documentId() == documentId) {
                PostingCursor cursor = mergeQueue.poll();
                totalScore += Bm25Scorer.score(
                        cursor.current().frequency(),
                        documentLength,
                        snapshot.averageDocumentLength(),
                        cursor.inverseDocumentFrequency(),
                        properties.getBm25K1(),
                        properties.getBm25B());
                matchedTermCount++;
                if (cursor.moveNext()) {
                    mergeQueue.offer(cursor);
                }
            }

            RepositorySearchResult candidate =
                    new RepositorySearchResult(documentId, totalScore, matchedTermCount);
            topResults.add(candidate);
        }

        return topResults.results();
    }

    /**
     * 判断 README 是否包含非 ASCII 空白内容，与 Python 构建端的规范化规则保持一致。
     */
    private boolean hasCorpusContent(String readme) {
        if (readme == null) {
            return false;
        }
        for (int index = 0; index < readme.length(); index++) {
            char character = readme.charAt(index);
            if (character != ' ' && character != 9 && character != 10
                    && character != 13 && character != 12 && character != 11) {
                return true;
            }
        }
        return false;
    }

    /**
     * 清洗特殊字符，并使用结巴搜索引擎模式进行分词。
     *
     * @param text 待分词文本
     * @return 标准化后的词项列表
     */
    private List<String> tokenize(String text) {
        String cleanedText = SPECIAL_CHARACTER_PATTERN.matcher(text).replaceAll(" ");
        if (!StringUtils.hasText(cleanedText)) {
            return List.of();
        }

        List<String> terms = new ArrayList<>();
        for (SegToken token : segmenter.get().process(cleanedText, JiebaSegmenter.SegMode.SEARCH)) {
            String term = token.word.trim().toLowerCase(Locale.ROOT);
            if (StringUtils.hasText(term) && !stopwordService.isStopword(term)) {
                terms.add(term);
            }
        }
        return terms;
    }

    /**
     * 将按文档主键递增追加的倒排链包装为只读索引。
     *
     * @param index 词项到倒排记录列表的映射
     * @return 只读倒排索引
     */
    private Map<String, List<Posting>> freezeIndex(Map<String, List<Posting>> index) {
        index.replaceAll((term, postings) -> Collections.unmodifiableList(postings));
        return Collections.unmodifiableMap(index);
    }

    /**
     * 使用带缓冲的紧凑二进制格式写入索引，并通过原子替换避免读取半成品文件。
     *
     * @param index 待写入的倒排索引
     */
    private void writeIndex(
            Map<String, List<Posting>> index,
            int documentCount,
            String corpusFingerprint,
            Map<Long, Integer> documentLengths) {
        Path indexPath = resolveIndexPath();
        Path parent = indexPath.getParent();
        Path temporaryPath = indexPath.resolveSibling(indexPath.getFileName() + ".tmp");
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(
                    Files.newOutputStream(temporaryPath), validatedBufferSize()))) {
                output.writeInt(INDEX_MAGIC);
                output.writeInt(INDEX_VERSION);
                output.writeInt(documentCount);
                output.writeUTF(corpusFingerprint);
                output.writeInt(documentLengths.size());
                List<Long> sortedDocumentIds = new ArrayList<>(documentLengths.keySet());
                Collections.sort(sortedDocumentIds);
                for (Long documentId : sortedDocumentIds) {
                    output.writeLong(documentId);
                    output.writeInt(documentLengths.get(documentId));
                }
                output.writeInt(index.size());
                List<String> sortedTerms = new ArrayList<>(index.keySet());
                Collections.sort(sortedTerms);
                for (String term : sortedTerms) {
                    output.writeUTF(term);
                    List<Posting> postings = index.get(term);
                    output.writeInt(postings.size());
                    for (Posting posting : postings) {
                        output.writeLong(posting.documentId());
                        output.writeInt(posting.frequency());
                    }
                }
            }
            replaceIndexFile(temporaryPath, indexPath);
        } catch (IOException exception) {
            throw new UncheckedIOException("写入仓库倒排索引失败: " + indexPath, exception);
        }
    }

    /**
     * 优先通过原子移动替换索引文件，不支持时回退到普通覆盖移动。
     *
     * @param temporaryPath 临时索引文件
     * @param indexPath 正式索引文件
     * @throws IOException 文件替换失败
     */
    private void replaceIndexFile(Path temporaryPath, Path indexPath) throws IOException {
        try {
            Files.move(temporaryPath, indexPath,
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporaryPath, indexPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * 校验索引文件头与格式版本。
     *
     * @param input 索引输入流
     * @throws IOException 文件读取失败或格式不兼容
     */
    private void validateFileHeader(DataInputStream input) throws IOException {
        if (input.readInt() != INDEX_MAGIC) {
            throw new IOException("索引文件标识不正确");
        }
        if (input.readInt() != INDEX_VERSION) {
            throw new IOException("索引文件版本不受支持");
        }
    }

    /**
     * 读取并校验集合长度，防止损坏文件导致异常内存分配。
     *
     * @param input 索引输入流
     * @param fieldName 长度字段名称
     * @return 合法的集合长度
     * @throws IOException 文件读取失败或长度非法
     */
    private int readCollectionSize(DataInputStream input, String fieldName) throws IOException {
        int size = input.readInt();
        if (size < 0 || size > MAX_COLLECTION_SIZE) {
            throw new IOException(fieldName + "非法: " + size);
        }
        return size;
    }

    /**
     * 获取规范化后的绝对索引路径。
     *
     * @return 索引文件绝对路径
     */
    private Path resolveIndexPath() {
        return Path.of(properties.getFilePath()).toAbsolutePath().normalize();
    }

    /**
     * 获取经过校验的文件读写缓冲区大小。
     *
     * @return 缓冲区大小
     */
    private int validatedBufferSize() {
        return Math.max(8_192, properties.getIoBufferSize());
    }

    /**
     * 根据预计元素数量计算 HashMap 初始容量，减少加载过程中的扩容次数。
     *
     * @param expectedSize 预计元素数量
     * @return HashMap 初始容量
     */
    private int hashMapCapacity(int expectedSize) {
        if (expectedSize < 12) {
            return 16;
        }
        return expectedSize >= 1_000_000_000 ? Integer.MAX_VALUE : (int) (expectedSize / 0.75f) + 1;
    }

    /**
     * 单条倒排记录。
     *
     * @param documentId 文档 ID
     * @param frequency 词项在文档中的出现频次
     */
    private record IndexSnapshot(
            Map<String, List<Posting>> index,
            int documentCount,
            String corpusFingerprint,
            Map<Long, Integer> documentLengths,
            double averageDocumentLength) {
    }

    private record Posting(long documentId, int frequency) {
    }

    /**
     * 多路归并过程中使用的倒排链游标。
     */
    private static final class PostingCursor {

        /** 当前游标对应的倒排链。 */
        private final List<Posting> postings;

        /** 当前倒排记录下标。 */
        private int index;

        /** 当前词项的 IDF。 */
        private final double inverseDocumentFrequency;

        /**
         * 创建指向倒排链第一条记录的游标。
         *
         * @param postings 非空倒排链
         * @param inverseDocumentFrequency 当前词项的 IDF
         */
        private PostingCursor(List<Posting> postings, double inverseDocumentFrequency) {
            this.postings = postings;
            this.inverseDocumentFrequency = inverseDocumentFrequency;
        }

        private double inverseDocumentFrequency() {
            return inverseDocumentFrequency;
        }

        /**
         * 获取当前倒排记录。
         *
         * @return 当前倒排记录
         */
        private Posting current() {
            return postings.get(index);
        }

        /**
         * 将游标移动到下一条倒排记录。
         *
         * @return 是否仍有可读取的倒排记录
         */
        private boolean moveNext() {
            index++;
            return index < postings.size();
        }
    }
}
