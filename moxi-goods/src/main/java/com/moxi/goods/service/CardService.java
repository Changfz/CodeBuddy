package com.moxi.goods.service;

import com.moxi.goods.entity.Card;

import java.util.List;

/** 卡项查询服务：对外提供上架可售卡项及其可用的项目范围。 */
public interface CardService {

    /** 上架可售卡项列表。 */
    List<Card> listOnSale();

    /** 按 id 查询未删除的卡项，不存在返回 null；不过滤上下架状态。 */
    Card findById(Long id);

    /** 查询卡项可用的项目范围。 */
    List<Long> listProjectIds(Long cardId);
}
