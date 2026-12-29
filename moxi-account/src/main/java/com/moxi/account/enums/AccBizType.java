package com.moxi.account.enums;

/** 账户流水业务类型。 */
public enum AccBizType {
    /** 次卡扣次（核销）。 */
    CARD_CONSUME,
    /** 储值充值。 */
    DEPOSIT,
    /** 储值余额消费。 */
    CONSUME_BALANCE,
    /** 退款。 */
    REFUND,
    /** 人工调整。 */
    ADJUST
}
