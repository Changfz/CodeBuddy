package com.moxi.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.account.entity.AccTransaction;
import com.moxi.account.entity.MemberCard;
import com.moxi.account.enums.AccBizType;
import com.moxi.account.enums.MemberCardStatus;
import com.moxi.account.mapper.AccTransactionMapper;
import com.moxi.account.mapper.MemberCardMapper;
import com.moxi.account.service.MemberCardService;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Card;
import com.moxi.goods.enums.CardType;
import com.moxi.goods.service.CardService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 会员卡实例：开卡、扣次/扣余额、储值充值、退款退回与到期处理，所有变动都记一条流水。 */
@Service
public class MemberCardServiceImpl extends ServiceImpl<MemberCardMapper, MemberCard>
        implements MemberCardService {

    private static final Logger log = LoggerFactory.getLogger(MemberCardServiceImpl.class);

    private final CardService cardService;
    private final AccTransactionMapper accTransactionMapper;

    public MemberCardServiceImpl(CardService cardService,
                                 AccTransactionMapper accTransactionMapper) {
        this.cardService = cardService;
        this.accTransactionMapper = accTransactionMapper;
    }

    @Override
    public List<MemberCard> listByMember(Long memberId, Integer status) {
        LambdaQueryWrapper<MemberCard> wrapper = new LambdaQueryWrapper<MemberCard>()
                .eq(MemberCard::getMemberId, memberId);
        if (status != null) {
            wrapper.eq(MemberCard::getStatus, status);
        }
        return this.list(wrapper.orderByDesc(MemberCard::getId));
    }

    @Override
    public MemberCard findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<MemberCard>().eq(MemberCard::getId, id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberCard openCard(Long memberId, Long cardId, Long orderId, BigDecimal paidAmount) {
        if (memberId == null || cardId == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "会员与卡项不能为空");
        }
        Card card = cardService.findById(cardId);
        if (card == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "卡项不存在，cardId=" + cardId);
        }
        if (card.getStatus() == null || card.getStatus() != 1) {
            log.warn("开卡失败：卡项 {} 已下架，会员 {}", cardId, memberId);
            throw new BusinessException(ErrorCode.PARAM_ERROR, "卡项已下架，无法开卡");
        }

        MemberCard mc = new MemberCard();
        mc.setStoreId(card.getStoreId() == null ? 1L : card.getStoreId());
        mc.setMemberId(memberId);
        mc.setCardId(card.getId());
        mc.setCardName(card.getName());
        mc.setCardType(card.getCardType());
        mc.setOrderId(orderId);
        mc.setTotalAmount(paidAmount == null ? card.getPrice() : paidAmount);
        mc.setStatus(MemberCardStatus.ACTIVE.getCode());
        mc.setVersion(0);

        int totalTimes = 0;
        BigDecimal balance = BigDecimal.ZERO;
        if (CardType.TIMES.name().equals(card.getCardType())) {
            totalTimes = card.getTimes() == null ? 0 : card.getTimes();
            if (totalTimes <= 0) {
                log.warn("开卡失败：次卡项 {} 未配置有效次数，会员 {}", cardId, memberId);
                throw new BusinessException(ErrorCode.PARAM_ERROR, "次卡未配置有效次数");
            }
        } else if (CardType.STORED.name().equals(card.getCardType())) {
            balance = card.getFaceValue() == null ? BigDecimal.ZERO : card.getFaceValue();
            if (balance.compareTo(BigDecimal.ZERO) <= 0) {
                log.warn("开卡失败：储值卡项 {} 未配置到账金额，会员 {}", cardId, memberId);
                throw new BusinessException(ErrorCode.PARAM_ERROR, "储值卡未配置到账金额");
            }
        }
        mc.setTotalTimes(totalTimes);
        mc.setRemainingTimes(totalTimes);
        mc.setBalance(balance);

        int validDays = card.getValidDays() == null ? 0 : card.getValidDays();
        if (validDays > 0) {
            mc.setExpireTime(LocalDateTime.now().plusDays(validDays));
        }

        this.save(mc);

        // 开卡即入账，留一条流水：次卡记次，储值卡记金额
        writeTransaction(mc, AccBizType.DEPOSIT,
                0, 0, totalTimes,
                BigDecimal.ZERO, BigDecimal.ZERO, balance,
                orderId == null ? null : String.valueOf(orderId), "开卡", "system");
        log.info("开卡成功：会员 {} 卡项 {}（{}）生成会员卡 {}，类型 {}，次数 {}，余额 {} 元，到期时间 {}",
                memberId, card.getId(), card.getName(), mc.getId(), mc.getCardType(),
                mc.getRemainingTimes(), mc.getBalance().toPlainString(), mc.getExpireTime());
        return mc;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberCard consumeTimes(Long memberCardId, int times, String bizNo, String operator) {
        if (times <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "扣次数量必须大于 0");
        }
        MemberCard card = requireActiveCard(memberCardId);
        if (!CardType.TIMES.name().equals(card.getCardType())
                && !CardType.PACKAGE.name().equals(card.getCardType())) {
            log.warn("核销扣次失败：会员卡 {} 类型 {} 不是次卡", memberCardId, card.getCardType());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该卡不是次卡，不能扣次");
        }
        int before = card.getRemainingTimes() == null ? 0 : card.getRemainingTimes();

        // 条件更新保证并发下不会扣成负数
        int affected = getBaseMapper().deductTimes(memberCardId, times);
        if (affected == 0) {
            log.warn("核销扣次失败：会员卡 {} 剩余 {} 次，本次需扣 {} 次，单号 {}",
                    memberCardId, before, times, bizNo);
            throw new BusinessException(ErrorCode.INTERNAL,
                    "剩余次数不足，当前 " + before + " 次，需要 " + times + " 次");
        }

        writeTransaction(card, AccBizType.CARD_CONSUME,
                -times, before, before - times,
                BigDecimal.ZERO, card.getBalance(), card.getBalance(),
                bizNo, "核销扣次", operator);

        log.info("核销扣次成功：会员卡 {} 单号 {} 扣 {} 次，剩余 {} → {} 次，操作人 {}",
                memberCardId, bizNo, times, before, before - times, operator);
        return this.findById(memberCardId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberCard consumeBalance(Long memberCardId, BigDecimal amount,
                                     String bizNo, String operator) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "扣款金额必须大于 0");
        }
        MemberCard card = requireActiveCard(memberCardId);
        if (!CardType.STORED.name().equals(card.getCardType())) {
            log.warn("扣余额失败：会员卡 {} 类型 {} 不是储值卡", memberCardId, card.getCardType());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该卡不是储值卡，不能扣余额");
        }
        BigDecimal before = card.getBalance() == null ? BigDecimal.ZERO : card.getBalance();

        int affected = getBaseMapper().deductBalance(memberCardId, amount);
        if (affected == 0) {
            log.warn("扣余额失败：会员卡 {} 当前余额 {} 元，需扣 {} 元，单号 {}",
                    memberCardId, before.toPlainString(), amount.toPlainString(), bizNo);
            throw new BusinessException(ErrorCode.INTERNAL,
                    "余额不足，当前 " + before.toPlainString() + " 元，需要 " + amount.toPlainString() + " 元");
        }

        writeTransaction(card, AccBizType.CONSUME_BALANCE,
                0, card.getRemainingTimes(), card.getRemainingTimes(),
                amount.negate(), before, before.subtract(amount),
                bizNo, "余额消费", operator);

        log.info("余额消费成功：会员卡 {} 单号 {} 扣 {} 元，余额 {} → {} 元，操作人 {}",
                memberCardId, bizNo, amount.toPlainString(), before.toPlainString(),
                before.subtract(amount).toPlainString(), operator);
        return this.findById(memberCardId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberCard deposit(Long memberCardId, BigDecimal amount,
                              String bizNo, String operator, String remark) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "充值金额必须大于 0");
        }
        MemberCard card = requireActiveCard(memberCardId);
        if (!CardType.STORED.name().equals(card.getCardType())) {
            log.warn("储值充值失败：会员卡 {} 类型 {} 不是储值卡", memberCardId, card.getCardType());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "该卡不是储值卡，不能充值");
        }
        BigDecimal before = card.getBalance() == null ? BigDecimal.ZERO : card.getBalance();
        getBaseMapper().addBalance(memberCardId, amount);

        writeTransaction(card, AccBizType.DEPOSIT,
                0, card.getRemainingTimes(), card.getRemainingTimes(),
                amount, before, before.add(amount), bizNo, remark == null ? "储值充值" : remark, operator);

        log.info("储值充值入账：会员卡 {} 单号 {} 充值 {} 元，余额 {} → {} 元，操作人 {}",
                memberCardId, bizNo, amount.toPlainString(), before.toPlainString(),
                before.add(amount).toPlainString(), operator);
        return this.findById(memberCardId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberCard restoreTimes(Long memberCardId, int times, String bizNo,
                                   String operator, String remark) {
        if (times <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "退回次数必须大于 0");
        }
        MemberCard card = this.findById(memberCardId);
        if (card == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员卡不存在，id=" + memberCardId);
        }
        int before = card.getRemainingTimes() == null ? 0 : card.getRemainingTimes();
        getBaseMapper().addTimes(memberCardId, times);

        writeTransaction(card, AccBizType.ADJUST,
                times, before, before + times,
                BigDecimal.ZERO, card.getBalance(), card.getBalance(),
                bizNo, remark == null ? "撤销核销退回次数" : remark, operator);
        log.info("退回次数成功：会员卡 {} 单号 {} 退回 {} 次，剩余 {} → {} 次，操作人 {}",
                memberCardId, bizNo, times, before, before + times, operator);
        return this.findById(memberCardId);
    }

    private MemberCard requireActiveCard(Long memberCardId) {
        MemberCard card = this.findById(memberCardId);
        if (card == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "会员卡不存在，id=" + memberCardId);
        }
        if (card.getStatus() == null || card.getStatus() != MemberCardStatus.ACTIVE.getCode()) {
            log.warn("会员卡 {} 当前状态 {} 不可用", memberCardId, card.getStatus());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "会员卡当前状态不可用");
        }
        if (card.getExpireTime() != null && card.getExpireTime().isBefore(LocalDateTime.now())) {
            log.warn("会员卡 {} 已过期，到期时间 {}", memberCardId, card.getExpireTime());
            throw new BusinessException(ErrorCode.PARAM_ERROR, "会员卡已过期");
        }
        return card;
    }

    @Override
    public int expireOverdueCards() {
        return getBaseMapper().expireOverdue();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberCard refundBalance(String bizNo, BigDecimal amount, String operator, String remark) {
        if (bizNo == null || bizNo.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "退款单号不能为空");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "退款金额必须大于 0");
        }
        Long cardId = accTransactionMapper.findCardIdByBizNo(bizNo);
        if (cardId == null) {
            // 这一单没用余额付过款，没有可退的卡内余额
            log.info("退款退回储值余额跳过：单号 {} 没有余额扣款记录", bizNo);
            return null;
        }
        // 只退这一单实际从卡里扣掉、且还没退过的部分，绝不凭空多出余额
        // 消费流水记的是负数（-128），取绝对值才是「扣掉多少」
        BigDecimal consumed = accTransactionMapper
                .sumByBizNo(bizNo, AccBizType.CONSUME_BALANCE.name()).abs();
        BigDecimal returned = accTransactionMapper
                .sumByBizNo(bizNo, AccBizType.REFUND.name()).abs();
        BigDecimal remain = consumed.subtract(returned);
        if (remain.compareTo(BigDecimal.ZERO) <= 0) {
            log.info("退款退回储值余额跳过：单号 {} 已退完（累计退回 {} 元）",
                    bizNo, returned.toPlainString());
            return null;
        }
        MemberCard card = this.findById(cardId);
        if (card == null) {
            log.warn("退款退回储值余额失败：单号 {} 扣款卡 {} 不存在", bizNo, cardId);
            throw new BusinessException(ErrorCode.NOT_FOUND, "扣款卡不存在，id=" + cardId);
        }
        BigDecimal actual = amount.min(remain);

        BigDecimal before = card.getBalance() == null ? BigDecimal.ZERO : card.getBalance();
        getBaseMapper().addBalance(cardId, actual);

        writeTransaction(card, AccBizType.REFUND,
                0, 0, 0,
                actual, before, before.add(actual),
                bizNo, remark == null ? "订单退款退回储值余额" : remark, operator);
        log.info("退款退回储值余额：单号 {} 会员卡 {} 退回 {} 元（本单可退上限 {} 元），余额 {} → {} 元，操作人 {}",
                bizNo, cardId, actual.toPlainString(), remain.toPlainString(),
                before.toPlainString(), before.add(actual).toPlainString(), operator);
        return this.findById(cardId);
    }

    @Override
    public int refundByOrder(Long orderId) {
        if (orderId == null) {
            return 0;
        }
        int count = getBaseMapper().refundByOrder(orderId);
        if (count > 0) {
            log.info("订单退款作废会员卡：订单 {} 作废 {} 张卡", orderId, count);
        }
        return count;
    }

    private void writeTransaction(MemberCard card, AccBizType bizType,
                                  int changeTimes, int beforeTimes, int afterTimes,
                                  BigDecimal changeAmount, BigDecimal beforeAmount, BigDecimal afterAmount,
                                  String bizNo, String remark, String operator) {
        AccTransaction tx = new AccTransaction();
        tx.setStoreId(card.getStoreId());
        tx.setMemberId(card.getMemberId());
        tx.setMemberCardId(card.getId());
        tx.setBizType(bizType.name());
        tx.setChangeTimes(changeTimes);
        tx.setChangeAmount(changeAmount);
        tx.setBeforeTimes(beforeTimes);
        tx.setAfterTimes(afterTimes);
        tx.setBeforeAmount(beforeAmount);
        tx.setAfterAmount(afterAmount);
        tx.setBizNo(bizNo);
        tx.setRemark(remark);
        tx.setOperator(operator);
        accTransactionMapper.insert(tx);
    }
}
