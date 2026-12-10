package com.moxi.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.marketing.dto.StaffPerformance;
import com.moxi.marketing.entity.CommissionRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface CommissionRecordMapper extends BaseMapper<CommissionRecord> {

    /** 按员工汇总业绩，已作废记录不计入。 */
    @Select("SELECT staff_id AS staffId, MAX(staff_name) AS staffName, "
            + "COUNT(1) AS bizCount, "
            + "COALESCE(SUM(base_amount), 0) AS performanceAmount, "
            + "COALESCE(SUM(commission_amount), 0) AS commissionAmount, "
            + "COALESCE(SUM(CASE WHEN status = 1 THEN commission_amount ELSE 0 END), 0) AS settledAmount, "
            + "COALESCE(SUM(CASE WHEN status = 0 THEN commission_amount ELSE 0 END), 0) AS unsettledAmount "
            + "FROM comm_record "
            + "WHERE store_id = #{storeId} AND status != 2 "
            + "AND biz_time >= #{start} AND biz_time < #{end} "
            + "GROUP BY staff_id ORDER BY commissionAmount DESC")
    List<StaffPerformance> summarizeByStaff(@Param("storeId") Long storeId,
                                            @Param("start") LocalDateTime start,
                                            @Param("end") LocalDateTime end);

    /** 批量打结算标记，只动未结算的，天然幂等。 */
    @Update("<script>"
            + "UPDATE comm_record SET settle_id = #{settleId}, status = 1 "
            + "WHERE staff_id = #{staffId} AND status = 0 "
            + "AND biz_time &gt;= #{start} AND biz_time &lt; #{end} "
            + "AND id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    int settle(@Param("settleId") Long settleId,
               @Param("staffId") Long staffId,
               @Param("ids") List<Long> ids,
               @Param("start") LocalDateTime start,
               @Param("end") LocalDateTime end);

    /** 撤销结算：记录回到未结算。 */
    @Update("UPDATE comm_record SET settle_id = NULL, status = 0 WHERE settle_id = #{settleId} AND status = 1")
    int unsettle(@Param("settleId") Long settleId);

    /** 作废某业务单据产生的提成（核销撤销/订单退款时调用）。 */
    @Update("UPDATE comm_record SET status = 2, remark = CONCAT(COALESCE(remark,''), #{reason}) "
            + "WHERE biz_type = #{bizType} AND biz_no = #{bizNo} AND status != 2")
    int voidByBiz(@Param("bizType") String bizType,
                  @Param("bizNo") String bizNo,
                  @Param("reason") String reason);
}
