package com.mes.posting.outbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mes.posting.outbox.entity.EventOutbox;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface EventOutboxMapper extends BaseMapper<EventOutbox> {
}
