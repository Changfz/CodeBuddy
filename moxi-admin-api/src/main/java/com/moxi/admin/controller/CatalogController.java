package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.service.CardService;
import com.moxi.goods.service.ProjectService;
import com.moxi.goods.service.StockService;
import com.moxi.goods.mapper.SkuMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 收银台商品目录：项目 / 卡项 / 商品，供收银员选择。 */
@RestController
@RequestMapping("/admin/catalog")
public class CatalogController {

    private final ProjectService projectService;
    private final CardService cardService;
    private final SkuMapper skuMapper;
    private final StockService stockService;

    public CatalogController(ProjectService projectService, CardService cardService,
                             SkuMapper skuMapper, StockService stockService) {
        this.projectService = projectService;
        this.cardService = cardService;
        this.skuMapper = skuMapper;
        this.stockService = stockService;
    }

    @GetMapping("/projects")
    public Result<List<Project>> projects() {
        return Result.ok(projectService.listEnabled());
    }

    @GetMapping("/cards")
    public Result<List<Card>> cards() {
        return Result.ok(cardService.listOnSale());
    }

    /** 商品列表带可用库存，避免收银员卖出无货商品。 */
    @GetMapping("/skus")
    public Result<List<Map<String, Object>>> skus(@RequestParam(defaultValue = "1") Long storeId) {
        List<Sku> skus = skuMapper.selectList(
                new LambdaQueryWrapper<Sku>()
                        .eq(Sku::getStatus, 1)
                        .eq(Sku::getDeleted, 0));
        List<Map<String, Object>> data = skus.stream().map(s -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", s.getId());
            m.put("skuName", s.getSkuName());
            m.put("price", s.getPrice());
            m.put("available", stockService.availableQuantity(storeId, s.getId()));
            return m;
        }).toList();
        return Result.ok(data);
    }

    /** 项目耗材清单：核销时据此带出默认消耗。 */
    @GetMapping("/projects/{id}/materials")
    public Result<?> projectMaterials(@PathVariable Long id) {
        return Result.ok(projectService.listMaterials(id));
    }

    /** 卡项可用项目：会员开卡后能约哪些项目。 */
    @GetMapping("/cards/{id}/projects")
    public Result<List<Long>> cardProjects(@PathVariable Long id) {
        return Result.ok(cardService.listProjectIds(id));
    }
}
