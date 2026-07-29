package com.searchengine.repository.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.searchengine.repository.entity.RepositoryEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 仓库表数据访问接口，继承 MyBatis-Plus 基础 CRUD 能力。
 */
@Mapper
public interface RepositoryMapper extends BaseMapper<RepositoryEntity> {
}
