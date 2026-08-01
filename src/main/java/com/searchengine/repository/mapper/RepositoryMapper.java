package com.searchengine.repository.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.searchengine.repository.entity.RepositoryEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 仓库表数据访问接口，继承 MyBatis-Plus 基础 CRUD 能力。
 */
@Mapper
public interface RepositoryMapper extends BaseMapper<RepositoryEntity> {

    /**
     * 根据 repositoryId 批量新增或更新仓库。
     *
     * <p>repositoryId 必须具有数据库唯一索引。已经存在的仓库会更新名称、地址和 README，
     * 不会创建重复数据。</p>
     *
     * @param repositories 待保存的仓库列表
     * @return MySQL 报告的受影响行数
     */
    @Insert("""
            <script>
            INSERT INTO repository (fullName, htmlUrl, readme, repositoryId)
            VALUES
            <foreach collection="repositories" item="repository" separator=",">
                (#{repository.fullName}, #{repository.htmlUrl}, #{repository.readme},
                 #{repository.repositoryId})
            </foreach>
            ON DUPLICATE KEY UPDATE
                fullName = VALUES(fullName),
                htmlUrl = VALUES(htmlUrl),
                readme = VALUES(readme)
            </script>
            """)
    int upsertBatch(@Param("repositories") List<RepositoryEntity> repositories);

    /**
     * 按指定主键列表查询仓库，并保持返回结果与主键参数相同的顺序。
     *
     * @param ids 仓库数据库主键列表
     * @return 按 ids 顺序排列的仓库列表
     */
    @Select("""
            <script>
            SELECT id, fullName, htmlUrl, readme, repositoryId
            FROM repository
            <choose>
                <when test="ids != null and ids.size() > 0">
                    WHERE id IN
                    <foreach collection="ids" item="id" open="(" separator="," close=")">
                        #{id}
                    </foreach>
                    ORDER BY FIELD(id,
                    <foreach collection="ids" item="id" separator=",">
                        #{id}
                    </foreach>
                    )
                </when>
                <otherwise>
                    WHERE 1 = 0
                </otherwise>
            </choose>
            </script>
            """)
    List<RepositoryEntity> selectByIdsInOrder(@Param("ids") List<Long> ids);
}
