package com.moxi.app.controller;

import com.moxi.account.entity.RechargeRule;
import com.moxi.account.service.RechargeRuleService;
import com.moxi.common.Result;
import com.moxi.goods.dto.ShopSpuView;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.GoodsCategory;
import com.moxi.goods.service.CardService;
import com.moxi.goods.service.GoodsCatalogService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 小程序商城：商品、卡项、充值档位。
 *
 * <p>这几个都是公开目录，登录前后都能看——顾客没登录时也想先看看有什么、
 * 多少钱，先要求登录只会把人挡在门外。下单才要登录。
 */
@RestController
@RequestMapping("/app/catalog")
public class AppShopController {

    private final GoodsCatalogService catalogService;
    private final CardService cardService;
    private final RechargeRuleService rechargeRuleService;

    public AppShopController(GoodsCatalogService catalogService,
                             CardService cardService,
                             RechargeRuleService rechargeRuleService) {
        this.catalogService = catalogService;
        this.cardService = cardService;
        this.rechargeRuleService = rechargeRuleService;
    }

    /** 商品分类，商城页顶部筛选条。 */
    @GetMapping("/goods/categories")
    public Result<List<GoodsCategory>> categories(@RequestParam(defaultValue = "1") Long storeId) {
        return Result.ok(catalogService.listCategories(storeId));
    }

    /** 商品列表：带价格区间与库存合计，售罄的也返回（前端灰显比凭空消失更好）。 */
    @GetMapping("/goods")
    public Result<List<ShopSpuView>> goods(@RequestParam(defaultValue = "1") Long storeId,
                                           @RequestParam(required = false) Long categoryId,
                                           @RequestParam(required = false) String keyword) {
        return Result.ok(catalogService.listSpus(storeId, categoryId, keyword));
    }

    /** 商品详情：带全部规格与各自库存。 */
    @GetMapping("/goods/{id}")
    public Result<ShopSpuView> goodsDetail(@RequestParam(defaultValue = "1") Long storeId,
                                           @PathVariable Long id) {
        ShopSpuView view = catalogService.detail(storeId, id);
        if (view == null) {
            return Result.fail(404, "商品不存在或已下架");
        }
        return Result.ok(view);
    }

    /** 在售卡项（次卡 / 储值卡 / 套餐）。 */
    @GetMapping("/cards")
    public Result<List<Card>> cards() {
        return Result.ok(cardService.listOnSale());
    }

    /** 充值档位：充多少送多少，小程序充值页直接照着渲染。 */
    @GetMapping("/recharge-rules")
    public Result<List<RechargeRule>> rechargeRules(@RequestParam(defaultValue = "1") Long storeId) {
        // list(1) 的 1 是 status=启用，不是门店号；停用的档位顾客点了充不了，不能露出来。
        // storeId 目前不参与过滤（单店），留着是为了多店时不改前端。
        return Result.ok(rechargeRuleService.list(1));
    }
}
