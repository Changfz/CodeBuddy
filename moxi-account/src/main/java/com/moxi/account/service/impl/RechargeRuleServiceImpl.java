package com.moxi.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.account.entity.RechargeRule;
import com.moxi.account.mapper.RechargeRuleMapper;
import com.moxi.account.service.RechargeRuleService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/** 充值规则维护：充多少送多少，按充值金额精确匹配，同店同门槛只能有一条。 */
@Service
public class RechargeRuleServiceImpl extends ServiceImpl<RechargeRuleMapper, RechargeRule>
        implements RechargeRuleService {

    private static final Logger log = LoggerFactory.getLogger(RechargeRuleServiceImpl.class);

    private static final Long DEFAULT_STORE = 1L;

    @Override
    public List<RechargeRule> list(Integer status) {
        LambdaQueryWrapper<RechargeRule> q = new LambdaQueryWrapper<>();
        if (status != null) {
            q.eq(RechargeRule::getStatus, status);
        }
        return this.list(q.orderByAsc(RechargeRule::getThresholdAmount));
    }

    @Override
    public RechargeRule findById(Long id) {
        if (id == null) {
            return null;
        }
        return this.getById(id);
    }

    @Override
    public RechargeRule matchByAmount(Long storeId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        Long store = storeId == null ? DEFAULT_STORE : storeId;
        // 精确等额匹配：充 1000 送 150，充 1200 不送，不按比例也不兜底
        return this.getOne(new LambdaQueryWrapper<RechargeRule>()
                .eq(RechargeRule::getStoreId, store)
                .eq(RechargeRule::getStatus, 1)
                .eq(RechargeRule::getThresholdAmount, amount)
                .last("limit 1"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RechargeRule create(RechargeRule rule) {
        validate(rule);
        Long store = rule.getStoreId() == null ? DEFAULT_STORE : rule.getStoreId();
        rule.setStoreId(store);

        // 同店同门槛只能有一条：否则「充 1000 送 150」与「充 1000 送 200」同时命中，送多少说不清
        Long dup = this.count(new LambdaQueryWrapper<RechargeRule>()
                .eq(RechargeRule::getStoreId, store)
                .eq(RechargeRule::getThresholdAmount, rule.getThresholdAmount()));
        if (dup != null && dup > 0) {
            log.warn("新增充值规则失败：门店 {} 充值 {} 元的规则已存在",
                    store, rule.getThresholdAmount().toPlainString());
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "已有充值 " + rule.getThresholdAmount().toPlainString() + " 元的规则，请直接修改那条");
        }

        if (rule.getStatus() == null) {
            rule.setStatus(1);
        }
        if (rule.getScope() == null || rule.getScope().isBlank()) {
            rule.setScope("全店通用");
        }
        this.save(rule);
        log.info("充值规则新增：id={} 门店 {} 充值 {} 元送 {} 元，范围 {}",
                rule.getId(), store, rule.getThresholdAmount().toPlainString(),
                rule.getGiftAmount().toPlainString(), rule.getScope());
        return rule;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RechargeRule update(Long id, RechargeRule rule) {
        RechargeRule exist = requireRule(id);
        validate(rule);

        BigDecimal threshold = rule.getThresholdAmount();
        Long dup = this.count(new LambdaQueryWrapper<RechargeRule>()
                .eq(RechargeRule::getStoreId, exist.getStoreId())
                .eq(RechargeRule::getThresholdAmount, threshold)
                .ne(RechargeRule::getId, id));
        if (dup != null && dup > 0) {
            log.warn("修改充值规则失败：门店 {} 充值 {} 元的规则已存在，规则 id={}",
                    exist.getStoreId(), threshold.toPlainString(), id);
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "已有充值 " + threshold.toPlainString() + " 元的规则，请直接修改那条");
        }

        exist.setThresholdAmount(threshold);
        exist.setGiftAmount(rule.getGiftAmount());
        exist.setScope(rule.getScope() == null || rule.getScope().isBlank() ? "全店通用" : rule.getScope());
        exist.setRemark(rule.getRemark());
        if (rule.getStatus() != null) {
            exist.setStatus(rule.getStatus());
        }
        this.updateById(exist);
        log.info("充值规则修改：id={} 充值 {} 元送 {} 元，范围 {}，状态 {}",
                id, exist.getThresholdAmount().toPlainString(),
                exist.getGiftAmount().toPlainString(), exist.getScope(), exist.getStatus());
        return exist;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        RechargeRule rule = requireRule(id);
        this.removeById(id);
        log.info("充值规则删除：id={} 充值 {} 元送 {} 元",
                id, rule.getThresholdAmount().toPlainString(),
                rule.getGiftAmount().toPlainString());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RechargeRule setStatus(Long id, Integer status) {
        RechargeRule rule = requireRule(id);
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "状态只能是 0 停用或 1 启用");
        }
        rule.setStatus(status);
        this.updateById(rule);
        log.info("充值规则状态变更：id={} 充值 {} 元送 {} 元，状态 {}（0 停用 / 1 启用）",
                id, rule.getThresholdAmount().toPlainString(),
                rule.getGiftAmount().toPlainString(), status);
        return rule;
    }

    @Override
    public RuleStats stats(Long storeId) {
        List<RechargeRule> all = this.list((Integer) null);
        int active = 0;
        RechargeRule top = null;
        for (RechargeRule r : all) {
            if (r.getStatus() != null && r.getStatus() == 1) {
                active++;
                if (top == null || r.getGiftAmount().compareTo(top.getGiftAmount()) > 0) {
                    top = r;
                }
            }
        }
        return new RuleStats(all.size(), active,
                top == null ? BigDecimal.ZERO : top.getGiftAmount(),
                top == null ? BigDecimal.ZERO : top.getThresholdAmount());
    }

    private RechargeRule requireRule(Long id) {
        RechargeRule rule = findById(id);
        if (rule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "充值规则不存在，id=" + id);
        }
        return rule;
    }

    private void validate(RechargeRule rule) {
        if (rule.getThresholdAmount() == null
                || rule.getThresholdAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "充值金额必须大于 0");
        }
        if (rule.getGiftAmount() == null
                || rule.getGiftAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "赠送金额不能小于 0");
        }
    }
}
