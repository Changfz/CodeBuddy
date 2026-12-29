package com.moxi.appointment.service;

import com.moxi.appointment.dto.CheckoutRequest;
import com.moxi.appointment.entity.Checkout;

import java.util.List;

/** 核销服务：到店消费结算与撤销。 */
public interface CheckoutService {

    /**
     * 到店核销：一次性完成「扣卡次数 + 扣商品库存 + 关闭预约」。
     * 任一步失败整体回滚，避免出现扣了次但没减库存的脏数据。
     */
    Checkout checkout(CheckoutRequest request);

    /** 按 id 查核销单。 */
    Checkout findById(Long id);

    /** 按核销单号查核销单。 */
    Checkout findByNo(String checkoutNo);

    /** 会员的核销记录。 */
    List<Checkout> listByMember(Long memberId);

    /** 撤销核销：退回次数与库存，需保留原核销单做审计。 */
    Checkout revoke(Long checkoutId, String reason, String operator);
}
