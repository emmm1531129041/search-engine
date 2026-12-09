package com.searchengine.index;

import org.junit.jupiter.api.Test;

import java.security.MessageDigest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * 验证 Java 端语料指纹与 Python FAISS 构建端使用相同的字节编码。
 */
class RepositoryIndexFingerprintTests {

    private static final String EXPECTED_FINGERPRINT =
            "6bfa757807c5e633f6fb5ce54a2b70faf4c63ed0db331b3e878a91a7b76382ae";

    @Test
    void shouldGenerateTheSameFingerprintAsPythonForTheSharedFixture() {
        MessageDigest digest = RepositoryCorpusFingerprint.newDigest();
        RepositoryCorpusFingerprint.update(digest, 1L, "# Java\nSpring Boot");
        RepositoryCorpusFingerprint.update(digest, 9L, "Redis 与 MySQL");

        assertEquals(EXPECTED_FINGERPRINT, RepositoryCorpusFingerprint.finish(digest));
    }

    @Test
    void shouldChangeFingerprintWhenDocumentIdentityOrContentChanges() {
        MessageDigest baselineDigest = RepositoryCorpusFingerprint.newDigest();
        RepositoryCorpusFingerprint.update(baselineDigest, 1L, "# Java\nSpring Boot");
        String baseline = RepositoryCorpusFingerprint.finish(baselineDigest);

        MessageDigest changedIdDigest = RepositoryCorpusFingerprint.newDigest();
        RepositoryCorpusFingerprint.update(changedIdDigest, 2L, "# Java\nSpring Boot");

        MessageDigest changedContentDigest = RepositoryCorpusFingerprint.newDigest();
        RepositoryCorpusFingerprint.update(changedContentDigest, 1L, "# Java 21\nSpring Boot");

        assertNotEquals(baseline, RepositoryCorpusFingerprint.finish(changedIdDigest));
        assertNotEquals(baseline, RepositoryCorpusFingerprint.finish(changedContentDigest));
    }
}
