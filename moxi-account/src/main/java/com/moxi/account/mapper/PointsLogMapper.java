package com.moxi.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.account.entity.PointsLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface PointsLogMapper extends BaseMapper<PointsLog> {

    /** 区间内发放的积分合计（只算正数发放，扣回的不冲抵）。 */
    @Select("SELECT COALESCE(SUM(change_points), 0) FROM mbr_points_log "
            + "WHERE store_id = #{storeId} AND change_points > 0 "
            + "AND create_time >= #{start} AND create_time < #{end}")
    int sumGain(@Param("storeId") Long storeId,
                @Param("start") LocalDateTime start,
                @Param("end") LocalDateTime end);
}
