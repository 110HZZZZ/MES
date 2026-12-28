package com.mes.modeling.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mes.modeling.entity.Machine;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MachineMapper extends BaseMapper<Machine> {

    /**
     * 容量占用（NFR-03）：数据库条件原子更新，影响行数 = 0 即容量已满。
     */
    @Update("""
            UPDATE machine
               SET current_qty = current_qty + 1,
                   version = version + 1
             WHERE id = #{id}
               AND current_qty < max_qty
            """)
    int tryOccupyCapacity(@Param("id") Long id);

    /**
     * 容量释放（TrackOut / 异常 Hold 补偿），不小于 0 兜底。
     */
    @Update("""
            UPDATE machine
               SET current_qty = GREATEST(current_qty - 1, 0),
                   version = version + 1
             WHERE id = #{id}
            """)
    int releaseCapacity(@Param("id") Long id);
}
