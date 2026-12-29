package com.moxi.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.goods.dto.ShopSpuView;
import com.moxi.goods.entity.GoodsCategory;
import com.moxi.goods.entity.GoodsSpu;
import com.moxi.goods.entity.InvStock;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.GoodsCategoryMapper;
import com.moxi.goods.mapper.GoodsSpuMapper;
import com.moxi.goods.mapper.InvStockMapper;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.goods.service.GoodsCatalogService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 商城目录实现。
 *
 * <p>只返回上架且未删除的分类、商品与规格；列表和详情都会把价格区间、库存合计算好，
 * 规格与库存按整批商品一次查回，避免逐商品查询造成 N+1。
 */
@Service
public class GoodsCatalogServiceImpl implements GoodsCatalogService {

    private final GoodsCategoryMapper categoryMapper;
    private final GoodsSpuMapper spuMapper;
    private final SkuMapper skuMapper;
    private final InvStockMapper stockMapper;

    public GoodsCatalogServiceImpl(GoodsCategoryMapper categoryMapper,
                                   GoodsSpuMapper spuMapper,
                                   SkuMapper skuMapper,
                                   InvStockMapper stockMapper) {
        this.categoryMapper = categoryMapper;
        this.spuMapper = spuMapper;
        this.skuMapper = skuMapper;
        this.stockMapper = stockMapper;
    }

    /** 上架分类，按排序号、id 升序。 */
    @Override
    public List<GoodsCategory> listCategories(Long storeId) {
        return categoryMapper.selectList(new LambdaQueryWrapper<GoodsCategory>()
                .eq(GoodsCategory::getStoreId, storeId)
                .eq(GoodsCategory::getStatus, 1)
                .eq(GoodsCategory::getDeleted, 0)
                .orderByAsc(GoodsCategory::getSortNo)
                .orderByAsc(GoodsCategory::getId));
    }

    /** 上架商品列表：汇总每款商品的在售规格数、价格区间与库存合计，不带规格明细。 */
    @Override
    public List<ShopSpuView> listSpus(Long storeId, Long categoryId, String keyword) {
        LambdaQueryWrapper<GoodsSpu> wrapper = new LambdaQueryWrapper<GoodsSpu>()
                .eq(GoodsSpu::getStoreId, storeId)
                .eq(GoodsSpu::getStatus, 1)
                .eq(GoodsSpu::getDeleted, 0);
        if (categoryId != null) {
            wrapper.eq(GoodsSpu::getCategoryId, categoryId);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(GoodsSpu::getName, keyword.trim());
        }
        wrapper.orderByAsc(GoodsSpu::getSortNo).orderByDesc(GoodsSpu::getId);

        List<GoodsSpu> spus = spuMapper.selectList(wrapper);
        if (spus.isEmpty()) {
            return List.of();
        }
        // 一次把整页的规格和库存捞出来，别在循环里按 spu 逐个查——商品一多就是 N+1
        List<Long> spuIds = spus.stream().map(GoodsSpu::getId).toList();
        List<Sku> allSkus = skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .in(Sku::getSpuId, spuIds)
                .eq(Sku::getStatus, 1)
                .eq(Sku::getDeleted, 0));
        Map<Long, BigDecimal> stockBySku = loadStock(storeId,
                allSkus.stream().map(Sku::getId).toList());

        Map<Long, List<Sku>> skusBySpu = new HashMap<>();
        for (Sku s : allSkus) {
            skusBySpu.computeIfAbsent(s.getSpuId(), k -> new ArrayList<>()).add(s);
        }

        List<ShopSpuView> data = new ArrayList<>(spus.size());
        for (GoodsSpu spu : spus) {
            List<Sku> skus = skusBySpu.getOrDefault(spu.getId(), List.of());
            ShopSpuView view = baseView(spu);
            view.setSkuCount(skus.size());
            // 价格区间只统计在售规格；没有规格时区间和库存都按 0 返回
            BigDecimal min = null;
            BigDecimal max = null;
            BigDecimal total = BigDecimal.ZERO;
            for (Sku s : skus) {
                BigDecimal price = s.getPrice() == null ? BigDecimal.ZERO : s.getPrice();
                if (min == null || price.compareTo(min) < 0) {
                    min = price;
                }
                if (max == null || price.compareTo(max) > 0) {
                    max = price;
                }
                total = total.add(stockBySku.getOrDefault(s.getId(), BigDecimal.ZERO));
            }
            view.setMinPrice(min == null ? BigDecimal.ZERO : min);
            view.setMaxPrice(max == null ? BigDecimal.ZERO : max);
            view.setStock(total);
            data.add(view);
        }
        return data;
    }

    /** 商品详情：返回全部在售规格及各自库存；商品不存在或已下架返回 null。 */
    @Override
    public ShopSpuView detail(Long storeId, Long spuId) {
        GoodsSpu spu = spuMapper.selectOne(new LambdaQueryWrapper<GoodsSpu>()
                .eq(GoodsSpu::getId, spuId)
                .eq(GoodsSpu::getStoreId, storeId)
                .eq(GoodsSpu::getStatus, 1)
                .eq(GoodsSpu::getDeleted, 0));
        if (spu == null) {
            return null;
        }
        List<Sku> skus = skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .eq(Sku::getSpuId, spuId)
                .eq(Sku::getStatus, 1)
                .eq(Sku::getDeleted, 0)
                .orderByAsc(Sku::getId));
        Map<Long, BigDecimal> stockBySku = loadStock(storeId,
                skus.stream().map(Sku::getId).toList());

        ShopSpuView view = baseView(spu);
        view.setSkuCount(skus.size());
        BigDecimal min = null;
        BigDecimal max = null;
        BigDecimal total = BigDecimal.ZERO;
        List<ShopSpuView.Sku> skuViews = new ArrayList<>(skus.size());
        for (Sku s : skus) {
            BigDecimal stock = stockBySku.getOrDefault(s.getId(), BigDecimal.ZERO);
            BigDecimal price = s.getPrice() == null ? BigDecimal.ZERO : s.getPrice();
            if (min == null || price.compareTo(min) < 0) {
                min = price;
            }
            if (max == null || price.compareTo(max) > 0) {
                max = price;
            }
            total = total.add(stock);

            ShopSpuView.Sku sv = new ShopSpuView.Sku();
            sv.setId(s.getId());
            sv.setSkuName(s.getSkuName());
            sv.setSpec(s.getSpec());
            sv.setPrice(price);
            sv.setStock(stock);
            // 库存为 0 即售罄，小程序据此禁用下单入口
            sv.setSoldOut(stock.compareTo(BigDecimal.ZERO) <= 0);
            skuViews.add(sv);
        }
        view.setMinPrice(min == null ? BigDecimal.ZERO : min);
        view.setMaxPrice(max == null ? BigDecimal.ZERO : max);
        view.setStock(total);
        view.setSkus(skuViews);
        return view;
    }

    /** 组装商品公共展示字段。 */
    private ShopSpuView baseView(GoodsSpu spu) {
        ShopSpuView view = new ShopSpuView();
        view.setId(spu.getId());
        view.setName(spu.getName());
        view.setSubtitle(spu.getSubtitle());
        view.setMainImage(spu.getMainImage());
        view.setCategoryId(spu.getCategoryId());
        return view;
    }

    /** 批量取库存，返回 skuId → 数量。没有库存记录视为 0。 */
    private Map<Long, BigDecimal> loadStock(Long storeId, List<Long> skuIds) {
        Map<Long, BigDecimal> result = new HashMap<>();
        if (skuIds.isEmpty()) {
            return result;
        }
        List<InvStock> stocks = stockMapper.selectList(new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getStoreId, storeId)
                .in(InvStock::getSkuId, skuIds));
        for (InvStock s : stocks) {
            result.put(s.getSkuId(), s.getQuantity() == null ? BigDecimal.ZERO : s.getQuantity());
        }
        return result;
    }
}
