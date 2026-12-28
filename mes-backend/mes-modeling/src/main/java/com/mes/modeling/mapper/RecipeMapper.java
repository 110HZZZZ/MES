package com.mes.modeling.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mes.modeling.entity.Recipe;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RecipeMapper extends BaseMapper<Recipe> {
}
