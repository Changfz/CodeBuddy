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

@Service
public class CardServiceImpl extends ServiceImpl<CardMapper, Card> implements CardService {

    private final CardProjectMapper cardProjectMapper;

    public CardServiceImpl(CardProjectMapper cardProjectMapper) {
        this.cardProjectMapper = cardProjectMapper;
    }

    @Override
    public List<Card> listOnSale() {
        return this.list(new LambdaQueryWrapper<Card>()
                .eq(Card::getStatus, 1)
                .eq(Card::getDeleted, 0)
                .orderByAsc(Card::getSortNo)
                .orderByAsc(Card::getId));
    }

    @Override
    public Card findById(Long id) {
        return this.getOne(new LambdaQueryWrapper<Card>()
                .eq(Card::getId, id)
                .eq(Card::getDeleted, 0));
    }

    @Override
    public List<Long> listProjectIds(Long cardId) {
        return cardProjectMapper.selectList(
                        new LambdaQueryWrapper<CardProject>().eq(CardProject::getCardId, cardId))
                .stream()
                .map(CardProject::getProjectId)
                .collect(Collectors.toList());
    }
}
