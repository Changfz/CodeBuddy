package com.moxi.account.service;

import com.moxi.account.entity.RechargeRule;

import java.math.BigDecimal;
import java.util.List;

/**
 * 充值规则维护：充多少送多少。
 *
 * <p>规则从充值页面里独立出来单独维护，改一条规则不会动到历史充值单——
 * 充值单在创建时就把命中的 ruleId 与赠送金额固化下来了。
 */
public interface RechargeRuleService {

    /** 全部规则，可按状态过滤（null 表示全部）。按充值门槛升序，方便按档位看。 */
    List<RechargeRule> list(Integer status);

    RechargeRule findById(Long id);

    /**
     * 按充值金额精确命中启用中的规则。
     * 与门店实际口径一致：充 1000 送 150，充 1200 不送（不按比例、不按最高档兜底）。
     *
     * @return 命中的规则，没有则返回 null
     */
    RechargeRule matchByAmount(Long storeId, BigDecimal amount);

    /** 新增充值规则，同店同充值门槛不可重复。 */
    RechargeRule create(RechargeRule rule);

    /** 修改充值规则，同店同充值门槛不可与其他规则重复。 */
    RechargeRule update(Long id, RechargeRule rule);

    /** 删除规则。历史充值单仍保留 ruleId，故只做物理删除，不做软删标记。 */
    void delete(Long id);

    /** 启用/停用。 */
    RechargeRule setStatus(Long id, Integer status);

    /** 规则概览：总数、启用数、最高赠送档。 */
    RuleStats stats(Long storeId);

    /** 规则概览数据。 */
    class RuleStats {
        private final int total;
        private final int active;
        private final BigDecimal topGift;
        private final BigDecimal topThreshold;

        public RuleStats(int total, int active, BigDecimal topGift, BigDecimal topThreshold) {
            this.total = total;
            this.active = active;
            this.topGift = topGift;
            this.topThreshold = topThreshold;
        }

        public int getTotal() {
            return total;
        }

        public int getActive() {
            return active;
        }

        public BigDecimal getTopGift() {
            return topGift;
        }

        public BigDecimal getTopThreshold() {
            return topThreshold;
        }
    }
}
