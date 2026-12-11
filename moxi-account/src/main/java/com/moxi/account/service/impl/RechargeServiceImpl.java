package com.moxi.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.entity.Recharge;
import com.moxi.account.entity.RechargeRule;
import com.moxi.account.enums.RechargeStatus;
import com.moxi.account.mapper.RechargeMapper;
import com.moxi.account.service.MemberCardService;
import com.moxi.account.service.RechargeRuleService;
import com.moxi.account.service.RechargeService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.enums.CardType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class RechargeServiceImpl extends ServiceImpl<RechargeMapper, Recharge>
        implements RechargeService {

    private static final Long DEFAULT_STORE = 1L;
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final RechargeRuleService rechargeRuleService;
    private final MemberCardService memberCardService;

    public RechargeServiceImpl(RechargeRuleService rechargeRuleService,
                               MemberCardService memberCardService) {
        this.rechargeRuleService = rechargeRuleService;
        this.memberCardService = memberCardService;
    }

    @Override
    public List<Recharge> list(String phone, String payMethod, Integer status,
                               LocalDate from, LocalDate to) {
        LambdaQueryWrapper<Recharge> q = new LambdaQueryWrapper<>();
        if (phone != null && !phone.isBlank()) {
            q.like(Recharge::getMemberPhone, phone.trim());
        }
        if (payMethod != null && !payMethod.isBlank()) {
            q.eq(Recharge::getPayMethod, payMethod.trim());
        }
        if (status != null) {
            q.eq(Recharge::getStatus, status);
        }
        if (from != null) {
            q.ge(Recharge::getCreateTime, from.atStartOfDay());
        }
        if (to != null) {
            // 结束日期按自然日闭区间：含当天 23:59:59
            q.lt(Recharge::getCreateTime, to.plusDays(1).atStartOfDay());
        }
        return this.list(q.orderByDesc(Recharge::getId));
    }

    @Override
    public Recharge findById(Long id) {
        if (id == null) {
            return null;
        }
        return this.getById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Recharge create(Long memberId, String phone, BigDecimal amount, BigDecimal giftAmount,
                           String payMethod, Integer status, String remark, String operator) {
        if (memberId == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "会员不能为空");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "充值金额必须大于 0");
        }

        MemberCard card = requireStoredCard(memberId);

        // 赠送金额：传了就用传入值，没传就按启用规则精确匹配自动算
        BigDecimal gift = giftAmount;
        Long ruleId = null;
        if (gift == null) {
            RechargeRule rule = rechargeRuleService.matchByAmount(card.getStoreId(), amount);
            gift = rule == null ? BigDecimal.ZERO : rule.getGiftAmount();
            ruleId = rule == null ? null : rule.getId();
        }
        if (gift.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "赠送金额不能小于 0");
        }

        Recharge r = new Recharge();
        r.setRechargeNo(generateNo());
        r.setStoreId(card.getStoreId() == null ? DEFAULT_STORE : card.getStoreId());
        r.setMemberId(memberId);
        r.setMemberPhone(phone);
        r.setMemberCardId(card.getId());
        r.setAmount(amount);
        r.setGiftAmount(gift);
        r.setPaidAmount(amount);
        r.setPayMethod(payMethod == null || payMethod.isBlank() ? "手动" : payMethod);
        r.setStatus(status == null ? RechargeStatus.DONE.getCode() : status);
        r.setRuleId(ruleId);
        r.setRemark(remark);
        r.setOperator(operator);

        // 直接完成的当场入账；待确认的只登记，等确认再入账
        if (r.getStatus() == RechargeStatus.DONE.getCode()) {
            deposit(r, card);
        }
        this.save(r);
        return r;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Recharge confirm(Long id, Long memberCardId, String operator) {
        Recharge r = requireRecharge(id);
        if (r.getStatus() == null || r.getStatus() != RechargeStatus.PENDING.getCode()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "只有待确认的充值单可以确认");
        }
        MemberCard card = memberCardId == null
                ? requireStoredCard(r.getMemberId())
                : requireStoredCardById(memberCardId);

        r.setMemberCardId(card.getId());
        deposit(r, card);
        r.setStatus(RechargeStatus.DONE.getCode());
        this.updateById(r);
        return r;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Recharge voidRecharge(Long id, String operator, String reason) {
        Recharge r = requireRecharge(id);
        if (r.getStatus() == null || r.getStatus() == RechargeStatus.VOID.getCode()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该充值单已作废");
        }

        // 已入账的要先把钱从卡里扣回来，否则作废单会白送余额
        if (r.getStatus() == RechargeStatus.DONE.getCode()) {
            MemberCard card = r.getMemberCardId() == null
                    ? null : memberCardService.findById(r.getMemberCardId());
            if (card == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "找不到充值入账的储值卡，无法作废");
            }
            BigDecimal back = r.getAmount().add(r.getGiftAmount());
            if (card.getBalance() != null && card.getBalance().compareTo(back) < 0) {
                throw new BusinessException(ErrorCode.PARAM_ERROR,
                        "卡内余额 " + card.getBalance().toPlainString()
                                + " 元不足冲回 " + back.toPlainString()
                                + " 元（已被消费），请先处理消费记录");
            }
            memberCardService.consumeBalance(card.getId(), back,
                    r.getRechargeNo(), operator);
        }

        r.setStatus(RechargeStatus.VOID.getCode());
        r.setRemark(appendRemark(r.getRemark(), reason));
        this.updateById(r);
        return r;
    }

    @Override
    public RechargeStats stats(LocalDate month) {
        LocalDate base = month == null ? LocalDate.now() : month;
        LocalDateTime start = base.withDayOfMonth(1).atStartOfDay();
        LocalDateTime end = start.plusMonths(1);

        RechargeMapper.RechargeSummary sum =
                getBaseMapper().summary(DEFAULT_STORE, start, end);
        BigDecimal unconsumed = getBaseMapper().unconsumedBalance(DEFAULT_STORE);

        return new RechargeStats(
                sum == null || sum.getAmount() == null ? BigDecimal.ZERO : sum.getAmount(),
                sum == null || sum.getRechargeCount() == null ? 0 : sum.getRechargeCount(),
                sum == null || sum.getScanCount() == null ? 0 : sum.getScanCount(),
                sum == null || sum.getManualCount() == null ? 0 : sum.getManualCount(),
                sum == null || sum.getGiftAmount() == null ? BigDecimal.ZERO : sum.getGiftAmount(),
                unconsumed == null ? BigDecimal.ZERO : unconsumed);
    }

    /** 入账：充值金额与赠送金额分两条流水记，方便对账时区分「收的钱」与「送的钱」。 */
    private void deposit(Recharge r, MemberCard card) {
        memberCardService.deposit(card.getId(), r.getAmount(), r.getRechargeNo(),
                r.getOperator(), "储值充值 " + r.getRechargeNo());
        if (r.getGiftAmount() != null && r.getGiftAmount().compareTo(BigDecimal.ZERO) > 0) {
            memberCardService.deposit(card.getId(), r.getGiftAmount(), r.getRechargeNo(),
                    r.getOperator(), "充值赠送 " + r.getRechargeNo());
        }
    }

    private Recharge requireRecharge(Long id) {
        Recharge r = findById(id);
        if (r == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "充值单不存在，id=" + id);
        }
        return r;
    }

    /** 充值只能充进储值卡：次卡没有余额概念。 */
    private MemberCard requireStoredCard(Long memberId) {
        List<MemberCard> cards = memberCardService.listByMember(memberId, 1);
        return cards.stream()
                .filter(c -> CardType.STORED.name().equals(c.getCardType()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "该会员还没有储值卡，请先在会员页开通储值卡后再充值"));
    }

    private MemberCard requireStoredCardById(Long memberCardId) {
        MemberCard card = memberCardService.findById(memberCardId);
        if (card == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员卡不存在，id=" + memberCardId);
        }
        if (!CardType.STORED.name().equals(card.getCardType())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "只能充值到储值卡");
        }
        return card;
    }

    private String appendRemark(String origin, String reason) {
        if (reason == null || reason.isBlank()) {
            return origin;
        }
        return origin == null || origin.isBlank() ? "作废：" + reason : origin + "；作废：" + reason;
    }

    /** 单号：MR + 时间戳 + 4 位随机，与订单号风格一致。 */
    private String generateNo() {
        return "MR" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }
}
