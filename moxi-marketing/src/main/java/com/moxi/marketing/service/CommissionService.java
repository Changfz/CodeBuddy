package com.moxi.marketing.service;

import com.moxi.marketing.dto.CommissionRuleRequest;
import com.moxi.marketing.dto.StaffPerformance;
import com.moxi.marketing.entity.CommissionRecord;
import com.moxi.marketing.entity.CommissionRule;
import com.moxi.marketing.entity.CommissionSettlement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 提成计提与结算。
 * <p>计提入口只接收「谁、对什么、多少钱」，不反向依赖业务模块，
 * 因此 order / appointment 都能安全依赖本模块而不产生循环。</p>
 */
public interface CommissionService {

    /**
     * 计提一条提成。
     *
     * @param storeId  门店
     * @param bizType  CHECKOUT（核销）或 ORDER（订单）
     * @param bizNo    核销单号 / 订单号，用于幂等与追溯
     * @param bizId    业务单据主键
     * @param itemType 计提对象类型：PROJECT / CARD / GOODS
     * @param itemId   项目、卡项或 SKU 的 id
     * @param itemName 名称快照
     * @param staffId  提成归属人，为空表示不计提
     * @param baseAmount 计提基数（项目按售价，商品按金额，卡项按实收）
     * @param quantity 数量，FIXED 规则下用于「单价 × 数量」
     * @return 生成的提成记录；无规则或不满足条件时返回 null
     */
    CommissionRecord accrue(Long storeId, String bizType, String bizNo, Long bizId,
                            String itemType, Long itemId, String itemName,
                            Long staffId, String staffName, Long memberId,
                            BigDecimal baseAmount, int quantity, LocalDateTime bizTime);

    /** 作废某业务单据的全部提成（撤销核销、退款时调用）。 */
    int voidByBiz(String bizType, String bizNo, String reason);

    /** 员工某区间的业绩与提成汇总。 */
    List<StaffPerformance> summarize(LocalDate start, LocalDate end, Long storeId);

    /** 某员工的提成明细。 */
    List<CommissionRecord> listRecords(Long staffId, Integer status, LocalDate start, LocalDate end);

    /** 结算某员工某区间未结算的提成，生成结算单。 */
    CommissionSettlement settle(Long staffId, LocalDate start, LocalDate end, String operator, String remark);

    /** 撤销结算单，明细回到未结算。 */
    CommissionSettlement unsettle(Long settlementId, String operator, String reason);

    List<CommissionSettlement> listSettlements(Long staffId, LocalDate start, LocalDate end);

    List<CommissionRule> listRules();

    CommissionRule createRule(CommissionRuleRequest request);

    CommissionRule updateRule(Long id, CommissionRuleRequest request);

    /** 停用规则（软删除，保留历史提成可追溯）。 */
    void disableRule(Long id);
}
