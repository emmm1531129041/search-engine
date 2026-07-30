package com.searchengine.index;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.huaban.analysis.jieba.JiebaSegmenter;
import com.huaban.analysis.jieba.SegToken;
import com.searchengine.repository.entity.RepositoryEntity;
import com.searchengine.repository.mapper.RepositoryMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
    private static final int INDEX_VERSION = 1;

    /** 防止损坏文件声明过大的集合长度。 */
    private static final int MAX_COLLECTION_SIZE = 10_000_000;

    /** 特殊字符清洗规则，只保留 Unicode 字母和数字。 */
    private static final Pattern SPECIAL_CHARACTER_PATTERN = Pattern.compile("[^\\p{L}\\p{N}]+");

    /** 日志记录器。 */
    private static final Logger LOGGER = LoggerFactory.getLogger(RepositoryIndexServiceImpl.class);

    /** 仓库表数据访问接口。 */
    private final RepositoryMapper repositoryMapper;

    /** 索引文件配置。 */
    private final RepositoryIndexProperties properties;

    /** 每个线程独立使用分词器，避免并发查询共享可变状态。 */
    private final ThreadLocal<JiebaSegmenter> segmenter = ThreadLocal.withInitial(JiebaSegmenter::new);

    /** 当前只读内存索引，重建或加载完成后一次性替换引用。 */
    private volatile Map<String, List<Posting>> inMemoryIndex = Map.of();

    /**
     * 创建仓库倒排索引服务。
     *
     * @param repositoryMapper 仓库表数据访问接口
     * @param properties 索引文件配置
     */
    public RepositoryIndexServiceImpl(RepositoryMapper repositoryMapper, RepositoryIndexProperties properties) {
        this.repositoryMapper = repositoryMapper;
        this.properties = properties;
    }

    /**
     * 应用启动时尝试加载已有索引，加载失败时保持空索引并记录原因。
     */
    @PostConstruct
    public void initializeIndex() {
        if (!Files.isRegularFile(resolveIndexPath())) {
            return;
        }
        try {
            loadIndex();
        } catch (RuntimeException exception) {
            LOGGER.warn("仓库倒排索引加载失败，将使用空索引，需重新构建索引", exception);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized int rebuildIndex() {
        List<RepositoryEntity> repositories = repositoryMapper.selectList(
                Wrappers.<RepositoryEntity>lambdaQuery()
                        .select(RepositoryEntity::getId, RepositoryEntity::getReadme)
                        .isNotNull(RepositoryEntity::getReadme));

        Map<String, Map<Long, Integer>> termFrequencies = new HashMap<>();
        int indexedDocumentCount = 0;
        for (RepositoryEntity repository : repositories) {
            if (repository.getId() == null || !StringUtils.hasText(repository.getReadme())) {
                continue;
            }
            indexedDocumentCount++;
            for (String term : tokenize(repository.getReadme())) {
                termFrequencies
                        .computeIfAbsent(term, ignored -> new HashMap<>())
                        .merge(repository.getId(), 1, Integer::sum);
            }
        }

        Map<String, List<Posting>> newIndex = freezeIndex(termFrequencies);
        writeIndex(newIndex);
        inMemoryIndex = newIndex;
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
            inMemoryIndex = Collections.unmodifiableMap(loadedIndex);
        } catch (IOException exception) {
            throw new UncheckedIOException("读取仓库倒排索引失败: " + indexPath, exception);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<RepositorySearchResult> search(String query) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }

        Map<String, List<Posting>> indexSnapshot = inMemoryIndex;
        Set<String> queryTerms = new LinkedHashSet<>(tokenize(query));
        PriorityQueue<PostingCursor> mergeQueue = new PriorityQueue<>(
                Comparator.comparingLong(cursor -> cursor.current().documentId()));

        for (String term : queryTerms) {
            List<Posting> postings = indexSnapshot.get(term);
            if (postings != null && !postings.isEmpty()) {
                mergeQueue.offer(new PostingCursor(postings));
            }
        }

        List<RepositorySearchResult> results = mergePostings(mergeQueue);
        results.sort(Comparator
                .comparingInt(RepositorySearchResult::frequency).reversed()
                .thenComparing(Comparator.comparingInt(RepositorySearchResult::matchedTermCount).reversed())
                .thenComparingLong(RepositorySearchResult::documentId));
        return List.copyOf(results);
    }

    /**
     * 使用优先队列对多个按文档 ID 排序的倒排链进行多路归并。
     *
     * @param mergeQueue 每个倒排链的游标队列
     * @return 已合并的文档词频结果
     */
    private List<RepositorySearchResult> mergePostings(PriorityQueue<PostingCursor> mergeQueue) {
        List<RepositorySearchResult> results = new ArrayList<>();
        while (!mergeQueue.isEmpty()) {
            long documentId = mergeQueue.peek().current().documentId();
            int totalFrequency = 0;
            int matchedTermCount = 0;

            while (!mergeQueue.isEmpty() && mergeQueue.peek().current().documentId() == documentId) {
                PostingCursor cursor = mergeQueue.poll();
                totalFrequency += cursor.current().frequency();
                matchedTermCount++;
                if (cursor.moveNext()) {
                    mergeQueue.offer(cursor);
                }
            }
            results.add(new RepositorySearchResult(documentId, totalFrequency, matchedTermCount));
        }
        return results;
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
            if (StringUtils.hasText(term)) {
                terms.add(term);
            }
        }
        return terms;
    }

    /**
     * 将可变词频表转换为按文档 ID 排序的只读内存索引。
     *
     * @param termFrequencies 词项到文档词频的映射
     * @return 只读倒排索引
     */
    private Map<String, List<Posting>> freezeIndex(Map<String, Map<Long, Integer>> termFrequencies) {
        Map<String, List<Posting>> index = new HashMap<>(hashMapCapacity(termFrequencies.size()));
        termFrequencies.forEach((term, frequencies) -> {
            List<Posting> postings = frequencies.entrySet().stream()
                    .map(entry -> new Posting(entry.getKey(), entry.getValue()))
                    .sorted(Comparator.comparingLong(Posting::documentId))
                    .toList();
            index.put(term, postings);
        });
        return Collections.unmodifiableMap(index);
    }

    /**
     * 使用带缓冲的紧凑二进制格式写入索引，并通过原子替换避免读取半成品文件。
     *
     * @param index 待写入的倒排索引
     */
    private void writeIndex(Map<String, List<Posting>> index) {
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

        /**
         * 创建指向倒排链第一条记录的游标。
         *
         * @param postings 非空倒排链
         */
        private PostingCursor(List<Posting> postings) {
            this.postings = postings;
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
