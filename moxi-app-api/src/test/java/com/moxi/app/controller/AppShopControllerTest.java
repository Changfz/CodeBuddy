package com.moxi.app.controller;

import com.moxi.account.entity.RechargeRule;
import com.moxi.account.service.RechargeRuleService;
import com.moxi.common.Result;
import com.moxi.goods.dto.ShopSpuView;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.GoodsCategory;
import com.moxi.goods.service.CardService;
import com.moxi.goods.service.GoodsCatalogService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AppShopControllerTest {

    private AppShopController build(GoodsCatalogService catalog, CardService cards,
                                    RechargeRuleService rules) {
        return new AppShopController(catalog, cards, rules);
    }

    @Test
    void categoriesPassStoreThrough() {
        GoodsCatalogService catalog = mock(GoodsCatalogService.class);
        GoodsCategory cat = new GoodsCategory();
        cat.setId(2L);
        cat.setName("洗护");
        when(catalog.listCategories(1L)).thenReturn(List.of(cat));

        Result<List<GoodsCategory>> r = build(catalog, mock(CardService.class),
                mock(RechargeRuleService.class)).categories(1L);

        assertEquals(1, r.getData().size());
        assertEquals("洗护", r.getData().get(0).getName());
    }

    @Test
    void goodsListPassesFilters() {
        GoodsCatalogService catalog = mock(GoodsCatalogService.class);
        ShopSpuView v = new ShopSpuView();
        v.setId(3L);
        v.setName("洗发水");
        when(catalog.listSpus(1L, 2L, "洗发")).thenReturn(List.of(v));

        Result<List<ShopSpuView>> r = build(catalog, mock(CardService.class),
                mock(RechargeRuleService.class)).goods(1L, 2L, "洗发");

        assertEquals(1, r.getData().size());
        assertEquals("洗发水", r.getData().get(0).getName());
        verify(catalog).listSpus(1L, 2L, "洗发");
    }

    @Test
    void missingGoodsReturns404() {
        GoodsCatalogService catalog = mock(GoodsCatalogService.class);
        when(catalog.detail(1L, 9L)).thenReturn(null);

        Result<ShopSpuView> r = build(catalog, mock(CardService.class),
                mock(RechargeRuleService.class)).goodsDetail(1L, 9L);

        assertEquals(404, r.getCode());
        assertNull(r.getData());
    }

    @Test
    void cardsOnSaleAreListed() {
        CardService cards = mock(CardService.class);
        when(cards.listOnSale()).thenReturn(List.of(new Card()));

        Result<List<Card>> r = build(mock(GoodsCatalogService.class), cards,
                mock(RechargeRuleService.class)).cards();

        assertEquals(1, r.getData().size());
    }

    @Test
    void rechargeRulesAreListed() {
        RechargeRuleService rules = mock(RechargeRuleService.class);
        RechargeRule rule = new RechargeRule();
        rule.setId(1L);
        rule.setThresholdAmount(new BigDecimal("500"));
        rule.setGiftAmount(new BigDecimal("50"));
        when(rules.list(1)).thenReturn(List.of(rule));

        Result<List<RechargeRule>> r = build(mock(GoodsCatalogService.class),
                mock(CardService.class), rules).rechargeRules(1L);

        assertEquals(1, r.getData().size());
        assertEquals(0, new BigDecimal("500").compareTo(r.getData().get(0).getThresholdAmount()));
    }
}
