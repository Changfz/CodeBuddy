package com.moxi.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.moxi.account.entity.Recharge;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Mapper
public interface RechargeMapper extends BaseMapper<Recharge> {

    /** 区间汇总：只算已完成的充值单，作废与待确认不入账。 */
    @Select("SELECT COUNT(1) AS rechargeCount, "
            + "COALESCE(SUM(amount), 0) AS amount, "
            + "COALESCE(SUM(gift_amount), 0) AS giftAmount, "
            + "COALESCE(SUM(CASE WHEN pay_method = '扫码' THEN 1 ELSE 0 END), 0) AS scanCount, "
            + "COALESCE(SUM(CASE WHEN pay_method <> '扫码' THEN 1 ELSE 0 END), 0) AS manualCount "
            + "FROM acc_recharge "
            + "WHERE store_id = #{storeId} AND status = 1 "
            + "AND create_time >= #{start} AND create_time < #{end}")
    RechargeSummary summary(@Param("storeId") Long storeId,
                            @Param("start") LocalDateTime start,
                            @Param("end") LocalDateTime end);

    /**
     * 未消耗余额（预收负债口径）：所有储值卡当前余额之和。
     * 充进去多少、花掉多少，最终都落在卡余额上，直接取余额最准。
     */
    @Select("SELECT COALESCE(SUM(balance), 0) FROM acc_member_card "
            + "WHERE store_id = #{storeId} AND card_type = 'STORED' AND status IN (1, 2)")
    BigDecimal unconsumedBalance(@Param("storeId") Long storeId);

    /** 充值单汇总行，供 service 组装。 */
    class RechargeSummary {
        private Integer rechargeCount;
        private BigDecimal amount;
        private BigDecimal giftAmount;
        private Integer scanCount;
        private Integer manualCount;

        public Integer getRechargeCount() {
            return rechargeCount;
        }

        public void setRechargeCount(Integer rechargeCount) {
            this.rechargeCount = rechargeCount;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public void setAmount(BigDecimal amount) {
            this.amount = amount;
        }

        public BigDecimal getGiftAmount() {
            return giftAmount;
        }

        public void setGiftAmount(BigDecimal giftAmount) {
            this.giftAmount = giftAmount;
        }

        public Integer getScanCount() {
            return scanCount;
        }

        public void setScanCount(Integer scanCount) {
            this.scanCount = scanCount;
        }

        public Integer getManualCount() {
            return manualCount;
        }

        public void setManualCount(Integer manualCount) {
            this.manualCount = manualCount;
        }
    }
}
