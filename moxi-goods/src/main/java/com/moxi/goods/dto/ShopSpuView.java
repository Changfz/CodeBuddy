package com.moxi.goods.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 商城商品卡：列表展示单位是 SPU，下单单位是 SKU。
 *
 * <p>不直接把 {@code GoodsSpu} 丢给前端，是因为列表要显示「¥58 起」和
 * 「2 个规格」，这些都得从 SKU 算出来。前端拿实体自己算会把这段逻辑
 * 复制到每个页面。
 */
@Data
public class ShopSpuView {

    private Long id;
    private String name;
    private String subtitle;
    private String mainImage;
    private Long categoryId;

    /** 全部规格里的最低价，用于列表显示「¥xx 起」。 */
    private BigDecimal minPrice;
    private BigDecimal maxPrice;
    /** 在售规格数；为 0 时前端整卡灰显。 */
    private int skuCount;
    /** 全部规格的可售库存合计，为 0 显示「已售罄」。 */
    private BigDecimal stock;

    /** 详情页才填，列表为空。 */
    private List<Sku> skus;

    @Data
    public static class Sku {
        private Long id;
        private String skuName;
        private String spec;
        private BigDecimal price;
        private BigDecimal stock;
        /** 库存为 0 时前端禁用加购。 */
        private boolean soldOut;
    }
}
