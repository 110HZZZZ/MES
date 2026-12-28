package com.mes.fsm.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mes.fsm.entity.Lot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface LotMapper extends BaseMapper<Lot> {

    /**
     * 状态转移的乐观锁更新（CAS）。
     * 影响行数 = 0 表示并发冲突或状态已被他人变更，调用方按 LOT_VERSION_CONFLICT 处理。
     */
    @Update("""
            UPDATE lot
               SET status = #{toStatus},
                   current_step_seq = #{stepSeq},
                   current_machine_id = #{machineId},
                   version = version + 1
             WHERE lot_id = #{lotId}
               AND version = #{version}
            """)
    int casUpdateStatus(@Param("lotId") String lotId,
                        @Param("toStatus") String toStatus,
                        @Param("stepSeq") Integer stepSeq,
                        @Param("machineId") Long machineId,
                        @Param("version") Integer version);
}
