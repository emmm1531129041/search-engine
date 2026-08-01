package com.searchengine.index;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 停用词服务，启动时将 classpath 中的停用词表一次性加载到内存。
 */
@Component
public class StopwordService {

    /** 停用词资源文件。 */
    private static final String STOPWORD_RESOURCE = "stopwords.txt";

    /** 只读停用词集合。 */
    private final Set<String> stopwords;

    /**
     * 加载并标准化停用词表。
     */
    public StopwordService() {
        this.stopwords = loadStopwords();
    }

    /**
     * 判断标准化词项是否属于停用词。
     *
     * @param term 已转换为小写的词项
     * @return 是否需要过滤
     */
    public boolean isStopword(String term) {
        return stopwords.contains(term);
    }

    /**
     * 获取当前停用词数量。
     *
     * @return 停用词数量
     */
    public int size() {
        return stopwords.size();
    }

    /**
     * 从 UTF-8 文本文件加载停用词，忽略空行和井号开头的注释。
     *
     * @return 只读停用词集合
     */
    private Set<String> loadStopwords() {
        ClassPathResource resource = new ClassPathResource(STOPWORD_RESOURCE);
        Set<String> loadedStopwords = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String stopword = line.trim().toLowerCase(Locale.ROOT);
                if (!stopword.isEmpty() && !stopword.startsWith("#")) {
                    loadedStopwords.add(stopword);
                }
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("加载停用词文件失败: " + STOPWORD_RESOURCE, exception);
        }
        return Collections.unmodifiableSet(loadedStopwords);
    }
}
