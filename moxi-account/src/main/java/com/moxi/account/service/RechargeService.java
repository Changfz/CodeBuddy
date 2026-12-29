package com.moxi.account.service;

import com.moxi.account.entity.Recharge;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 充值中心：充值记录与入账。
 *
 * <p>一笔充值 = 充值金额 + 赠送金额，确认后一次性充进会员的储值卡。
 * 「待确认」是给扫码收款留的缓冲：钱到账了才点确认，避免挂账。
 */
public interface RechargeService {

    /** 记录列表，按条件过滤。日期区间按自然日闭区间解释。 */
    List<Recharge> list(String phone, String payMethod, Integer status,
                        LocalDate from, LocalDate to);

    /** 按 id 查充值单，id 为空时返回 null。 */
    Recharge findById(Long id);

    /**
     * 新建充值单。
     * 赠送金额为空时按启用规则精确匹配自动算；传了值就尊重传入值。
     *
     * @param status 1 直接完成（立即入账）/ 2 待确认（只登记）
     */
    Recharge create(Long memberId, String phone, BigDecimal amount, BigDecimal giftAmount,
                    String payMethod, Integer status, String remark, String operator);

    /** 确认待确认的充值单，把金额充进储值卡。 */
    Recharge confirm(Long id, Long memberCardId, String operator);

    /** 作废：已完成的先回滚余额，再置为已作废。 */
    Recharge voidRecharge(Long id, String operator, String reason);

    /** 概览：本月充值总额、笔数、赠送金额、未消耗余额。 */
    RechargeStats stats(LocalDate month);

    /** 概览数据。 */
    class RechargeStats {
        private final BigDecimal monthAmount;
        private final int monthCount;
        private final int scanCount;
        private final int manualCount;
        private final BigDecimal monthGift;
        private final BigDecimal unconsumed;

        public RechargeStats(BigDecimal monthAmount, int monthCount, int scanCount,
                             int manualCount, BigDecimal monthGift, BigDecimal unconsumed) {
            this.monthAmount = monthAmount;
            this.monthCount = monthCount;
            this.scanCount = scanCount;
            this.manualCount = manualCount;
            this.monthGift = monthGift;
            this.unconsumed = unconsumed;
        }

        public BigDecimal getMonthAmount() {
            return monthAmount;
        }

        public int getMonthCount() {
            return monthCount;
        }

        public int getScanCount() {
            return scanCount;
        }

        public int getManualCount() {
            return manualCount;
        }

        public BigDecimal getMonthGift() {
            return monthGift;
        }

        public BigDecimal getUnconsumed() {
            return unconsumed;
        }
    }
}
