package com.moxi.goods.service;

import com.moxi.goods.dto.ShopSpuView;
import com.moxi.goods.entity.GoodsCategory;

import java.util.List;

/**
 * 商城目录：小程序端的商品浏览。
 *
 * <p>与管理端库存页的区别是只读、只出上架商品，且把「有没有货」算好了一起给——
 * 小程序点进商品才发现售罄，体验比列表上直接灰掉差得多。
 */
public interface GoodsCatalogService {

    /** 上架分类，按 sort_no 升序。 */
    List<GoodsCategory> listCategories(Long storeId);

    /**
     * 上架商品列表。带价格区间与库存合计，不带规格明细。
     *
     * @param categoryId 可空，按分类筛选
     * @param keyword    可空，按商品名模糊搜索
     */
    List<ShopSpuView> listSpus(Long storeId, Long categoryId, String keyword);

    /** 商品详情：带全部在售规格与各自库存。不存在或已下架返回 null。 */
    ShopSpuView detail(Long storeId, Long spuId);
}
