package com.moxi.goods.enums;

/** 卡项类型。 */
public enum CardType {
    /** 次卡 / 疗程卡：按次数扣减。 */
    TIMES,
    /** 储值卡：按金额扣减。 */
    STORED,
    /** 套餐：组合多个项目，按套餐内次数扣减。 */
    PACKAGE
}
