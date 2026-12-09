package com.searchengine.index;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Java 与 Python 共用的 README 语料指纹编码。
 */
public final class RepositoryCorpusFingerprint {

    /** 与 Python index_fingerprint.py 完全一致的算法版本前缀。 */
    private static final byte[] PREFIX =
            "repository-readme-corpus-v1\\0".getBytes(StandardCharsets.UTF_8);

    private RepositoryCorpusFingerprint() {
    }

    /**
     * 创建带算法版本前缀的 SHA-256 摘要。
     */
    public static MessageDigest newDigest() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(PREFIX);
            return digest;
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前 Java 环境不支持 SHA-256", exception);
        }
    }

    /**
     * 按固定 big-endian 格式写入数据库主键、README UTF-8 字节长度和原始内容。
     */
    public static void update(MessageDigest digest, long documentId, String readme) {
        byte[] content = readme.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Long.BYTES).putLong(documentId).array());
        digest.update(ByteBuffer.allocate(Long.BYTES).putLong(content.length).array());
        digest.update(content);
    }

    /**
     * 返回 64 位小写十六进制 SHA-256 指纹。
     */
    public static String finish(MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest());
    }
}
