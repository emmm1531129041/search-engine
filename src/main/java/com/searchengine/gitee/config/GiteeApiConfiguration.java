package com.searchengine.gitee.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 启用 Gitee 接口相关的配置绑定。
 */
@Configuration
@EnableConfigurationProperties(GiteeApiProperties.class)
public class GiteeApiConfiguration {
}
