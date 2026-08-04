package com.searchengine.repository.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 仓库表实体，对应数据库中的 repository 表。
 */
@TableName("repository")
public class RepositoryEntity {

    /** 本地数据库自增主键。 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 仓库完整名称。 */
    @TableField("fullName")
    private String fullName;

    /** 仓库网页地址。 */
    @TableField("htmlUrl")
    private String htmlUrl;

    /** 仓库 README 正文。 */
    @TableField("readme")
    private String readme;

    /** Gitee 仓库唯一标识。 */
    @TableField("repositoryId")
    private Long repositoryId;

    /**
     * 获取数据库自增主键。
     *
     * @return 主键值
     */
    public Long getId() {
        return id;
    }

    /**
     * 设置数据库自增主键。
     *
     * @param id 主键值
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 获取仓库完整名称。
     *
     * @return 仓库完整名称
     */
    public String getFullName() {
        return fullName;
    }

    /**
     * 设置仓库完整名称。
     *
     * @param fullName 仓库完整名称
     */
    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    /**
     * 获取仓库网页地址。
     *
     * @return 仓库网页地址
     */
    public String getHtmlUrl() {
        return htmlUrl;
    }

    /**
     * 设置仓库网页地址。
     *
     * @param htmlUrl 仓库网页地址
     */
    public void setHtmlUrl(String htmlUrl) {
        this.htmlUrl = htmlUrl;
    }

    /**
     * 获取仓库 README 正文。
     *
     * @return README 正文
     */
    public String getReadme() {
        return readme;
    }

    /**
     * 设置仓库 README 正文。
     *
     * @param readme README 正文
     */
    public void setReadme(String readme) {
        this.readme = readme;
    }

    /**
     * 获取 Gitee 仓库唯一标识。
     *
     * @return Gitee 仓库唯一标识
     */
    public Long getRepositoryId() {
        return repositoryId;
    }

    /**
     * 设置 Gitee 仓库唯一标识。
     *
     * @param repositoryId Gitee 仓库唯一标识
     */
    public void setRepositoryId(Long repositoryId) {
        this.repositoryId = repositoryId;
    }
}
