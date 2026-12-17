package com.moxi.marketing.mapper;

import com.moxi.marketing.dto.CardOpenStat;
import com.moxi.marketing.dto.DailySettlement;
import com.moxi.marketing.dto.ProjectSales;
import com.moxi.marketing.dto.StockFlow;
import com.moxi.marketing.dto.StockTurnover;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 报表查询。全部走只读 SQL，不落中间表：
 * 数据量上来后再考虑按日预聚合，现阶段直接查订单/核销/库存流水。
 */
@Mapper
public interface ReportMapper {

    /** 日结：只统计已支付且未全额退款的订单，退款单列。 */
    @Select("SELECT COUNT(1) AS orderCount, "
            + "COALESCE(SUM(paid_amount), 0) AS payAmount, "
            + "COALESCE(SUM(refund_amount), 0) AS refundAmount, "
            + "COALESCE(SUM(paid_amount - refund_amount), 0) AS netAmount, "
            + "COALESCE(SUM(CASE WHEN pay_type = 'CASH' THEN paid_amount ELSE 0 END), 0) AS cashAmount, "
            + "COALESCE(SUM(CASE WHEN pay_type = 'WECHAT' THEN paid_amount ELSE 0 END), 0) AS wechatAmount, "
            + "COALESCE(SUM(CASE WHEN pay_type = 'ALIPAY' THEN paid_amount ELSE 0 END), 0) AS alipayAmount, "
            + "COALESCE(SUM(CASE WHEN pay_type = 'BALANCE' THEN paid_amount ELSE 0 END), 0) AS balanceAmount, "
            + "COALESCE(SUM(CASE WHEN pay_type = 'QRCODE' THEN paid_amount ELSE 0 END), 0) AS qrCodeAmount, "
            + "COALESCE(SUM(CASE WHEN pay_type = 'CARD' THEN paid_amount ELSE 0 END), 0) AS cardAmount "
            + "FROM ord_order "
            + "WHERE store_id = #{storeId} AND deleted = 0 AND status IN (1, 2, 3) "
            + "AND pay_time >= #{start} AND pay_time < #{end}")
    DailySettlement dailySettlement(@Param("storeId") Long storeId,
                                    @Param("start") LocalDateTime start,
                                    @Param("end") LocalDateTime end);

    /**
     * 区间每日净收入（实收 - 退款），趋势图专用。
     *
     * <p>首页要画 7/30 天折线并对比上一周期，逐日调日结会变成 2N 条 SQL；
     * 这里一条 GROUP BY 取完，缺的日期由调用方补零。
     */
    @Select("SELECT DATE(pay_time) AS statDate, "
            + "COALESCE(SUM(paid_amount - refund_amount), 0) AS netAmount "
            + "FROM ord_order "
            + "WHERE store_id = #{storeId} AND deleted = 0 AND status IN (1, 2, 3) "
            + "AND pay_time >= #{start} AND pay_time < #{end} "
            + "GROUP BY DATE(pay_time)")
    List<DailySettlement> dailyNetAmounts(@Param("storeId") Long storeId,
                                          @Param("start") LocalDateTime start,
                                          @Param("end") LocalDateTime end);

    /** 当天新开卡数量与金额。 */
    @Select("SELECT COUNT(1) AS cnt, COALESCE(SUM(total_amount), 0) AS amount "
            + "FROM acc_member_card "
            + "WHERE store_id = #{storeId} AND create_time >= #{start} AND create_time < #{end}")
    CardOpenStat cardOpenStat(@Param("storeId") Long storeId,
                              @Param("start") LocalDateTime start,
                              @Param("end") LocalDateTime end);

    /** 项目销量：按核销单统计，已撤销的不算。 */
    @Select("SELECT c.project_id AS projectId, "
            + "COALESCE(MAX(c.project_name), '未知项目') AS projectName, "
            + "COUNT(1) AS checkoutCount, "
            + "COALESCE(SUM(CASE WHEN c.deduct_times > 0 THEN c.deduct_times ELSE 1 END), 0) AS totalTimes, "
            + "COALESCE(SUM(COALESCE(p.price, 0) * CASE WHEN c.deduct_times > 0 THEN c.deduct_times ELSE 1 END), 0) AS amount, "
            + "COUNT(DISTINCT c.member_id) AS memberCount "
            + "FROM app_checkout c "
            + "LEFT JOIN prd_project p ON p.id = c.project_id "
            + "WHERE c.store_id = #{storeId} AND c.status = 1 AND c.project_id IS NOT NULL "
            + "AND c.checkout_time >= #{start} AND c.checkout_time < #{end} "
            + "GROUP BY c.project_id ORDER BY totalTimes DESC")
    List<ProjectSales> projectSales(@Param("storeId") Long storeId,
                                    @Param("start") LocalDateTime start,
                                    @Param("end") LocalDateTime end);

    /** 区间出库量（按绝对值累加，含核销耗材与销售出库）。 */
    @Select("SELECT t.sku_id AS skuId, "
            + "COALESCE(SUM(CASE WHEN t.change_qty < 0 THEN -t.change_qty ELSE 0 END), 0) AS outQuantity, "
            + "COALESCE(SUM(CASE WHEN t.change_qty > 0 THEN t.change_qty ELSE 0 END), 0) AS inQuantity "
            + "FROM inv_transaction t "
            + "WHERE t.store_id = #{storeId} AND t.create_time >= #{start} AND t.create_time < #{end} "
            + "GROUP BY t.sku_id")
    List<StockFlow> stockFlow(@Param("storeId") Long storeId,
                              @Param("start") LocalDateTime start,
                              @Param("end") LocalDateTime end);

    @Select("SELECT k.id AS skuId, k.sku_name AS skuName, p.name AS spuName, "
            + "COALESCE(s.quantity, 0) AS closingQuantity "
            + "FROM goods_sku k "
            + "LEFT JOIN goods_spu p ON p.id = k.spu_id "
            + "LEFT JOIN inv_stock s ON s.sku_id = k.id AND s.store_id = #{storeId} "
            + "WHERE k.deleted = 0 AND k.status = 1")
    List<StockTurnover> skuWithStock(@Param("storeId") Long storeId);

    /** 提成口径的营业额：核销按项目售价、订单按实收。 */
    @Select("SELECT COALESCE(SUM(paid_amount - refund_amount), 0) FROM ord_order "
            + "WHERE store_id = #{storeId} AND deleted = 0 AND status IN (1, 2, 3) "
            + "AND pay_time >= #{start} AND pay_time < #{end}")
    BigDecimal revenue(@Param("storeId") Long storeId,
                       @Param("start") LocalDateTime start,
                       @Param("end") LocalDateTime end);
}
