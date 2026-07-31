package com.searchengine.repository.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.searchengine.repository.entity.RepositoryEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 仓库表数据访问接口，继承 MyBatis-Plus 基础 CRUD 能力。
 */
@Mapper
public interface RepositoryMapper extends BaseMapper<RepositoryEntity> {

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
