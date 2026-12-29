package com.moxi.account.service;

import com.moxi.account.entity.MemberCard;

import java.math.BigDecimal;
import java.util.List;

/** 会员卡实例管理：开卡、核销扣次/扣余额、充值、退款退回与到期作废。 */
public interface MemberCardService {

    /** 会员持有卡列表（可按状态过滤，status 为 null 表示全部）。 */
    List<MemberCard> listByMember(Long memberId, Integer status);

    MemberCard findById(Long id);

    /**
     * 开卡：会员购买卡项后生成卡实例。
     * 次卡写入 totalTimes / remainingTimes；储值卡写入 balance = faceValue。
     *
     * @param orderId 购买来源订单，可为 null（线下手工开卡）
     */
    MemberCard openCard(Long memberId, Long cardId, Long orderId, BigDecimal paidAmount);

    /**
     * 核销扣次。次数不足或卡已失效时抛 BusinessException。
     *
     * @param bizNo 核销单号，写入流水便于追溯
     * @return 扣次后的卡实例
     */
    MemberCard consumeTimes(Long memberCardId, int times, String bizNo, String operator);

    /**
     * 核销扣储值余额。
     */
    MemberCard consumeBalance(Long memberCardId, BigDecimal amount, String bizNo, String operator);

    /** 储值充值（追加余额）。 */
    MemberCard deposit(Long memberCardId, BigDecimal amount, String bizNo, String operator, String remark);

    /**
     * 退回次数（撤销核销时使用）。与扣次走同一张表，但流水类型区分，便于对账。
     */
    MemberCard restoreTimes(Long memberCardId, int times, String bizNo, String operator, String remark);

    /**
     * 退款原路退回储值卡。
     *
     * <p>余额支付的订单退钱时，钱必须回到扣款的那张卡里——退到别处
     * 等于凭空多出一笔余额。扣款卡按流水 bizNo 反查，不靠调用方猜。
     *
     * @param bizNo 原订单号，用于反查扣款卡与已退金额
     * @return 退回后的卡实例；该单没有余额扣款记录时返回 null
     */
    MemberCard refundBalance(String bizNo, BigDecimal amount, String operator, String remark);

    /**
     * 订单退款后作废该单开出的卡，返回作废张数。
     *
     * <p>卡项订单退款，钱退了卡还生效就是白送；状态置 4「已退款」。
     */
    int refundByOrder(Long orderId);

    /**
     * 把到期的卡置为「已过期」，返回处理张数。
     *
     * <p>状态 3 早就定义好了，但一直没人写——卡过期后仍停在「生效」，
     * 列表上显示生效、扣次时却报「已过期」，两边对不上。
     */
    int expireOverdueCards();
}
