package com.moxi.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.CardProject;
import com.moxi.goods.mapper.CardMapper;
import com.moxi.goods.mapper.CardProjectMapper;
import com.moxi.goods.service.CardService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 卡项查询实现。
 *
 * <p>统一过滤软删除（deleted=0）；只有小程序端可售列表额外限定上架（status=1）。
 */
@Service
public class CardServiceImpl extends ServiceImpl<CardMapper, Card> implements CardService {

    private final CardProjectMapper cardProjectMapper;

    public CardServiceImpl(CardProjectMapper cardProjectMapper) {
        this.cardProjectMapper = cardProjectMapper;
    }

    /** 上架可售卡项，按排序号升序、同序按 id 升序。 */
    @Override
    public List<Card> listOnSale() {
        return this.list(new LambdaQueryWrapper<Card>()
                .eq(Card::getStatus, 1)
                .eq(Card::getDeleted, 0)
                .orderByAsc(Card::getSortNo)
                .orderByAsc(Card::getId));
    }

    /** 按 id 查询未删除卡项，不过滤上下架状态。 */
    @Override
    public Card findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<Card>()
                .eq(Card::getId, id)
                .eq(Card::getDeleted, 0));
    }

    /** 卡项可用的项目范围：从 card_project 关联表取项目 id 列表。 */
    @Override
    public List<Long> listProjectIds(Long cardId) {
        return cardProjectMapper.selectList(
                        new LambdaQueryWrapper<CardProject>().eq(CardProject::getCardId, cardId))
                .stream()
                .map(CardProject::getProjectId)
                .collect(Collectors.toList());
    }
}
