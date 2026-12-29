package com.moxi.marketing.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.marketing.dto.CommissionRuleRequest;
import com.moxi.marketing.dto.StaffPerformance;
import com.moxi.marketing.entity.CommissionRecord;
import com.moxi.marketing.entity.CommissionRule;
import com.moxi.marketing.entity.CommissionSettlement;
import com.moxi.marketing.enums.CommCalcType;
import com.moxi.marketing.enums.CommStatus;
import com.moxi.marketing.mapper.CommissionRecordMapper;
import com.moxi.marketing.mapper.CommissionRuleMapper;
import com.moxi.marketing.mapper.CommissionSettlementMapper;
import com.moxi.marketing.service.CommissionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 提成服务实现：规则匹配、提成计提、作废与结算。
 * 计提靠 comm_record 唯一索引防重，结算靠状态条件更新防止重复结算。
 */
@Service
public class CommissionServiceImpl extends ServiceImpl<CommissionRecordMapper, CommissionRecord>
        implements CommissionService {

    private static final Logger log = LoggerFactory.getLogger(CommissionServiceImpl.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final CommissionRuleMapper ruleMapper;
    private final CommissionSettlementMapper settlementMapper;

    public CommissionServiceImpl(CommissionRuleMapper ruleMapper,
                                 CommissionSettlementMapper settlementMapper) {
        this.ruleMapper = ruleMapper;
        this.settlementMapper = settlementMapper;
    }

    /** 按命中规则计算并落一条提成记录；无规则、金额为 0 或重复计提时不新增。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommissionRecord accrue(Long storeId, String bizType, String bizNo, Long bizId,
                                   String itemType, Long itemId, String itemName,
                                   Long staffId, String staffName, Long memberId,
                                   BigDecimal baseAmount, int quantity, LocalDateTime bizTime) {
        if (staffId == null || bizNo == null) {
            return null;
        }
        Long effectiveStoreId = storeId == null ? 1L : storeId;
        CommissionRule rule = ruleMapper.matchRule(effectiveStoreId, itemType, itemId);
        if (rule == null) {
            log.debug("无匹配提成规则 store={} itemType={} itemId={}", effectiveStoreId, itemType, itemId);
            return null;
        }

        BigDecimal base = baseAmount == null ? BigDecimal.ZERO : baseAmount;
        BigDecimal amount = calculate(rule, base, quantity);
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }

        CommissionRecord record = new CommissionRecord();
        record.setStoreId(effectiveStoreId);
        record.setBizType(bizType);
        record.setBizNo(bizNo);
        record.setBizId(bizId);
        record.setRuleId(rule.getId());
        record.setMemberId(memberId);
        record.setStaffId(staffId);
        record.setStaffName(staffName);
        record.setItemType(itemType);
        record.setItemId(itemId);
        record.setProjectName(itemName);
        record.setBaseAmount(base);
        record.setCalcType(rule.getCalcType());
        record.setRate(rule.getRate() == null ? BigDecimal.ZERO : rule.getRate());
        record.setCommissionAmount(amount);
        record.setStatus(CommStatus.UNSETTLED.getCode());
        record.setBizTime(bizTime == null ? LocalDateTime.now() : bizTime);
        record.setRemark("按规则「" + rule.getRuleName() + "」计提");

        try {
            this.save(record);
        } catch (DuplicateKeyException e) {
            // 同一单据同一人重复计提：唯一索引挡住，返回已存在的那条
            log.info("提成已存在，跳过重复计提 bizNo={} staffId={}", bizNo, staffId);
            return this.getOne(new LambdaQueryWrapper<CommissionRecord>()
                    .eq(CommissionRecord::getBizType, bizType)
                    .eq(CommissionRecord::getBizNo, bizNo)
                    .eq(CommissionRecord::getStaffId, staffId)
                    .eq(CommissionRecord::getItemType, itemType)
                    .eq(CommissionRecord::getItemId, itemId));
        }
        log.info("提成计提成功 bizType={} bizNo={} itemType={} itemId={} staffId={} baseAmount={} commissionAmount={}",
                bizType, bizNo, itemType, itemId, staffId, base, amount);
        return record;
    }

    /** RATE：基数 × 比例；FIXED：固定额 × 数量。金额保留 2 位，四舍五入。 */
    BigDecimal calculate(CommissionRule rule, BigDecimal baseAmount, int quantity) {
        if (CommCalcType.RATE.name().equals(rule.getCalcType())) {
            BigDecimal rate = rule.getRate() == null ? BigDecimal.ZERO : rule.getRate();
            return baseAmount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal fixed = rule.getFixedAmount() == null ? BigDecimal.ZERO : rule.getFixedAmount();
        int qty = quantity <= 0 ? 1 : quantity;
        return fixed.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
    }

    /** 作废某业务单据产生的全部提成。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int voidByBiz(String bizType, String bizNo, String reason) {
        int affected = getBaseMapper().voidByBiz(bizType, bizNo,
                "；作废：" + (reason == null ? "" : reason));
        if (affected > 0) {
            log.info("提成已作废 bizType={} bizNo={} count={} reason={}",
                    bizType, bizNo, affected, reason);
        }
        return affected;
    }

    /** 汇总区间内员工业绩与提成。 */
    @Override
    public List<StaffPerformance> summarize(LocalDate start, LocalDate end, Long storeId) {
        requireRange(start, end);
        return getBaseMapper().summarizeByStaff(storeId == null ? 1L : storeId,
                start.atStartOfDay(), end.plusDays(1).atStartOfDay());
    }

    /** 查询员工提成明细，可按状态与业务日期过滤。 */
    @Override
    public List<CommissionRecord> listRecords(Long staffId, Integer status,
                                              LocalDate start, LocalDate end) {
        LambdaQueryWrapper<CommissionRecord> wrapper = new LambdaQueryWrapper<>();
        if (staffId != null) {
            wrapper.eq(CommissionRecord::getStaffId, staffId);
        }
        if (status != null) {
            wrapper.eq(CommissionRecord::getStatus, status);
        }
        if (start != null) {
            wrapper.ge(CommissionRecord::getBizTime, start.atStartOfDay());
        }
        if (end != null) {
            wrapper.lt(CommissionRecord::getBizTime, end.plusDays(1).atStartOfDay());
        }
        return this.list(wrapper.orderByDesc(CommissionRecord::getBizTime));
    }

    /** 结算员工区间内未结算的提成，生成结算单并回写明细。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommissionSettlement settle(Long staffId, LocalDate start, LocalDate end,
                                       String operator, String remark) {
        if (staffId == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "员工不能为空");
        }
        requireRange(start, end);
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = end.plusDays(1).atStartOfDay();

        List<CommissionRecord> pending = this.list(new LambdaQueryWrapper<CommissionRecord>()
                .eq(CommissionRecord::getStaffId, staffId)
                .eq(CommissionRecord::getStatus, CommStatus.UNSETTLED.getCode())
                .ge(CommissionRecord::getBizTime, from)
                .lt(CommissionRecord::getBizTime, to));
        if (pending.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该区间没有待结算的提成");
        }

        BigDecimal total = pending.stream()
                .map(CommissionRecord::getCommissionAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        CommissionSettlement settlement = new CommissionSettlement();
        settlement.setSettleNo("CS" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000)));
        settlement.setStoreId(pending.get(0).getStoreId());
        settlement.setStaffId(staffId);
        settlement.setStaffName(pending.get(0).getStaffName());
        settlement.setPeriodStart(start);
        settlement.setPeriodEnd(end);
        settlement.setRecordCount(pending.size());
        settlement.setTotalAmount(total);
        settlement.setStatus(1);
        settlement.setOperator(operator);
        settlement.setRemark(remark);
        settlementMapper.insert(settlement);

        List<Long> ids = pending.stream().map(CommissionRecord::getId).toList();
        int affected = getBaseMapper().settle(settlement.getId(), staffId, ids, from, to);
        if (affected != pending.size()) {
            log.warn("提成结算明细数不一致 settleNo={} staffId={} expected={} actual={}",
                    settlement.getSettleNo(), staffId, pending.size(), affected);
            throw new BusinessException(ErrorCode.INTERNAL,
                    "结算明细数不一致，预期 " + pending.size() + "，实际 " + affected);
        }
        log.info("提成结算完成 no={} staff={} count={} amount={}",
                settlement.getSettleNo(), staffId, pending.size(), total);
        return settlement;
    }

    /** 撤销结算单，相关提成明细回到未结算状态。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommissionSettlement unsettle(Long settlementId, String operator, String reason) {
        CommissionSettlement settlement = settlementMapper.selectById(settlementId);
        if (settlement == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "结算单不存在");
        }
        if (settlement.getStatus() != null && settlement.getStatus() == 2) {
            log.warn("结算单已撤销，不能重复撤销 settlementId={} settleNo={}",
                    settlementId, settlement.getSettleNo());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "结算单已撤销");
        }
        getBaseMapper().unsettle(settlementId);
        settlement.setStatus(2);
        settlement.setOperator(operator);
        settlement.setRemark((settlement.getRemark() == null ? "" : settlement.getRemark() + "；")
                + "撤销：" + reason);
        settlementMapper.updateById(settlement);
        log.info("提成结算已撤销 settlementId={} settleNo={} operator={} reason={}",
                settlementId, settlement.getSettleNo(), operator, reason);
        return settlement;
    }

    /** 查询提成结算单列表。 */
    @Override
    public List<CommissionSettlement> listSettlements(Long staffId, LocalDate start, LocalDate end) {
        LambdaQueryWrapper<CommissionSettlement> wrapper = new LambdaQueryWrapper<>();
        if (staffId != null) {
            wrapper.eq(CommissionSettlement::getStaffId, staffId);
        }
        if (start != null) {
            wrapper.ge(CommissionSettlement::getPeriodStart, start);
        }
        if (end != null) {
            wrapper.le(CommissionSettlement::getPeriodEnd, end);
        }
        return settlementMapper.selectList(wrapper.orderByDesc(CommissionSettlement::getId));
    }

    /** 查询全部提成规则，按优先级倒序。 */
    @Override
    public List<CommissionRule> listRules() {
        return ruleMapper.selectList(new LambdaQueryWrapper<CommissionRule>()
                .orderByDesc(CommissionRule::getPriority)
                .orderByAsc(CommissionRule::getId));
    }

    /** 新建提成规则。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommissionRule createRule(CommissionRuleRequest request) {
        validateRule(request);
        CommissionRule rule = new CommissionRule();
        applyRule(rule, request);
        ruleMapper.insert(rule);
        log.info("提成规则创建成功 ruleId={} ruleName={}", rule.getId(), rule.getRuleName());
        return rule;
    }

    /** 修改提成规则。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommissionRule updateRule(Long id, CommissionRuleRequest request) {
        CommissionRule rule = ruleMapper.selectById(id);
        if (rule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "提成规则不存在");
        }
        validateRule(request);
        applyRule(rule, request);
        ruleMapper.updateById(rule);
        log.info("提成规则更新成功 ruleId={} ruleName={}", rule.getId(), rule.getRuleName());
        return rule;
    }

    /** 停用提成规则（软删除，保留历史提成关联）。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void disableRule(Long id) {
        CommissionRule rule = ruleMapper.selectById(id);
        if (rule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "提成规则不存在");
        }
        rule.setStatus(0);
        ruleMapper.updateById(rule);
        log.info("提成规则已停用 ruleId={} ruleName={}", rule.getId(), rule.getRuleName());
    }

    private void validateRule(CommissionRuleRequest request) {
        String calcType = request.getCalcType();
        if (!CommCalcType.RATE.name().equals(calcType) && !CommCalcType.FIXED.name().equals(calcType)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "计算方式只能是 RATE 或 FIXED");
        }
        if (CommCalcType.RATE.name().equals(calcType)) {
            BigDecimal rate = request.getRate();
            if (rate == null || rate.compareTo(BigDecimal.ZERO) < 0
                    || rate.compareTo(BigDecimal.ONE) > 0) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "比例必须在 0 到 1 之间");
            }
        } else {
            BigDecimal fixed = request.getFixedAmount();
            if (fixed == null || fixed.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "固定提成金额必须大于 0");
            }
        }
    }

    private void applyRule(CommissionRule rule, CommissionRuleRequest request) {
        rule.setStoreId(request.getStoreId() == null ? 1L : request.getStoreId());
        rule.setRuleName(request.getRuleName());
        rule.setRoleCode(request.getRoleCode() == null ? "THERAPIST" : request.getRoleCode());
        rule.setBizType(request.getBizType());
        rule.setTargetId(request.getTargetId());
        rule.setCalcType(request.getCalcType());
        rule.setRate(request.getRate() == null ? BigDecimal.ZERO : request.getRate());
        rule.setFixedAmount(request.getFixedAmount() == null ? BigDecimal.ZERO : request.getFixedAmount());
        rule.setPriority(request.getPriority() == null ? 0 : request.getPriority());
        rule.setStatus(request.getStatus() == null ? 1 : request.getStatus());
    }

    private void requireRange(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "起止日期不能为空");
        }
        if (end.isBefore(start)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "结束日期不能早于开始日期");
        }
    }

    /** 供报表侧复用：把日期区间的右端点转成「次日 00:00」便于半开区间查询。 */
    static LocalDateTime endExclusive(LocalDate end) {
        return LocalDateTime.of(end.plusDays(1), LocalTime.MIN);
    }
}
