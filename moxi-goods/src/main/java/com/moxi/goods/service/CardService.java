package com.moxi.goods.service;

import com.moxi.goods.entity.Card;

import java.util.List;

public interface CardService {

    /** 上架可售卡项列表。 */
    List<Card> listOnSale();

    Card findById(Long id);

    /** 查询卡项可用的项目范围。 */
    List<Long> listProjectIds(Long cardId);
}
