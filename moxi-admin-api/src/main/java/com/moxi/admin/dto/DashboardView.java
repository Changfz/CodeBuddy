package com.moxi.admin.dto;

import com.moxi.marketing.dto.DailySettlement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 首页概览：一屏之内回答「今天怎么样」。
 *
 * <p>门店早上开门第一件事是看今天有几单、几个人来、钱收了多少、有没有该补的货。
 * 这些数分散在报表、预约、库存、消息四个模块里，逐个页面翻太慢，所以在后端合成一个结构。
 * 全部是只读聚合，不写库。
 */
public record DashboardView(
        LocalDate date,
        Today today,
        Today yesterday,
        Trend trend,
        List<AppointmentLine> appointments,
        List<StockLine> lowStock,
        List<NoticeLine> pendingNotices) {

    /** 今天的几个关键数字。 */
    public record Today(
            int orderCount,
            BigDecimal payAmount,
            BigDecimal refundAmount,
            BigDecimal netAmount,
            int appointmentCount,
            int arrivalCount,
            int memberCount,
            int pendingNoticeCount,
            int lowStockCount) {

        /** 从日结结构取数，省得 controller 里再抄一遍字段名。 */
        public static Today of(DailySettlement s, int appointmentCount, int arrivalCount,
                               int memberCount, int pendingNoticeCount, int lowStockCount) {
            return new Today(
                    s.getOrderCount() == null ? 0 : s.getOrderCount(),
                    s.getPayAmount() == null ? BigDecimal.ZERO : s.getPayAmount(),
                    s.getRefundAmount() == null ? BigDecimal.ZERO : s.getRefundAmount(),
                    s.getNetAmount() == null ? BigDecimal.ZERO : s.getNetAmount(),
                    appointmentCount,
                    arrivalCount,
                    memberCount,
                    pendingNoticeCount,
                    lowStockCount);
        }
    }

    /**
     * 近 N 天实收趋势（净收入），用于画折线。
     *
     * <p>previous 与 amounts 一一对应，是上一周期同位置的金额，
     * 页面拿它画虚线对比；没有历史数据时补零。
     */
    public record Trend(List<String> dates, List<BigDecimal> amounts,
                        List<BigDecimal> previous, BigDecimal total) {
    }

    public record AppointmentLine(
            Long id,
            String memberPhone,
            String projectName,
            String therapistName,
            String startTime,
            String endTime,
            Integer status) {
    }

    public record StockLine(
            Long skuId,
            String skuName,
            BigDecimal quantity,
            Integer warnStock) {
    }

    public record NoticeLine(
            Long id,
            String memberPhone,
            String title,
            String noticeType) {
    }
}
