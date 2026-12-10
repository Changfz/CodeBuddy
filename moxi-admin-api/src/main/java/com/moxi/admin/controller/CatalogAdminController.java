package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.CardProject;
import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.ProjectMaterial;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.CardMapper;
import com.moxi.goods.mapper.CardProjectMapper;
import com.moxi.goods.mapper.ProjectMapper;
import com.moxi.goods.mapper.ProjectMaterialMapper;
import com.moxi.goods.mapper.SkuMapper;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 项目与卡项的配置维护。
 *
 * <p>与 {@link CatalogController} 的区别：那个是收银台选单用的，
 * 只返回「在售的」；这个给管理页面用，要看得见下架的、能改上下架状态、
 * 能维护耗材清单与卡项可用范围。
 */
@RestController
@RequestMapping("/admin/catalog-admin")
public class CatalogAdminController {

    private final ProjectMapper projectMapper;
    private final CardMapper cardMapper;
    private final ProjectMaterialMapper materialMapper;
    private final CardProjectMapper cardProjectMapper;
    private final SkuMapper skuMapper;

    public CatalogAdminController(ProjectMapper projectMapper,
                                  CardMapper cardMapper,
                                  ProjectMaterialMapper materialMapper,
                                  CardProjectMapper cardProjectMapper,
                                  SkuMapper skuMapper) {
        this.projectMapper = projectMapper;
        this.cardMapper = cardMapper;
        this.materialMapper = materialMapper;
        this.cardProjectMapper = cardProjectMapper;
        this.skuMapper = skuMapper;
    }

    /** 全部项目（含下架），带耗材清单。 */
    @GetMapping("/projects")
    public Result<List<Map<String, Object>>> projects(@RequestParam(required = false) String keyword,
                                                      @RequestParam(required = false) Integer status) {
        LambdaQueryWrapper<Project> q = new LambdaQueryWrapper<Project>()
                .eq(Project::getDeleted, 0);
        if (status != null) q.eq(Project::getStatus, status);
        if (keyword != null && !keyword.isBlank()) q.like(Project::getName, keyword.trim());
        q.orderByAsc(Project::getCategory).orderByAsc(Project::getId);

        List<Project> projects = projectMapper.selectList(q);
        if (projects.isEmpty()) return Result.ok(List.of());

        // 耗材一次批量查，按项目分组，不逐条查
        List<Long> ids = projects.stream().map(Project::getId).toList();
        List<ProjectMaterial> mats = materialMapper.selectList(
                new LambdaQueryWrapper<ProjectMaterial>().in(ProjectMaterial::getProjectId, ids));
        Map<Long, List<ProjectMaterial>> matsByProject = mats.stream()
                .collect(Collectors.groupingBy(ProjectMaterial::getProjectId));

        // 耗材名同样批量
        List<Long> skuIds = mats.stream().map(ProjectMaterial::getSkuId).distinct().toList();
        Map<Long, String> skuNames = skuIds.isEmpty() ? Map.of()
                : skuMapper.selectBatchIds(skuIds).stream()
                .collect(Collectors.toMap(Sku::getId, Sku::getSkuName, (a, b) -> a));

        List<Map<String, Object>> data = new ArrayList<>(projects.size());
        for (Project p : projects) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", p.getId());
            m.put("name", p.getName());
            m.put("category", p.getCategory());
            m.put("price", p.getPrice());
            m.put("durationMin", p.getDurationMin());
            m.put("pointsEligible", p.getPointsEligible());
            m.put("commissionEligible", p.getCommissionEligible());
            m.put("status", p.getStatus());
            m.put("remark", p.getRemark());

            List<Map<String, Object>> ms = new ArrayList<>();
            for (ProjectMaterial pm : matsByProject.getOrDefault(p.getId(), List.of())) {
                Map<String, Object> one = new HashMap<>();
                one.put("skuId", pm.getSkuId());
                one.put("skuName", skuNames.getOrDefault(pm.getSkuId(), "商品 " + pm.getSkuId()));
                one.put("quantity", pm.getQuantity());
                ms.add(one);
            }
            m.put("materials", ms);
            data.add(m);
        }
        return Result.ok(data);
    }

    /** 上下架项目。 */
    @PostMapping("/projects/{id}/status")
    public Result<Project> projectStatus(@PathVariable Long id, @RequestParam Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "status 只能是 0（下架）或 1（上架）");
        }
        Project p = projectMapper.selectById(id);
        if (p == null || Objects.equals(p.getDeleted(), 1)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在，id=" + id);
        }
        Project update = new Project();
        update.setId(id);
        update.setStatus(status);
        projectMapper.updateById(update);
        return Result.ok(projectMapper.selectById(id));
    }

    /** 改项目价格与时长这类常调字段。 */
    @PostMapping("/projects/{id}")
    public Result<Project> projectUpdate(@PathVariable Long id,
                                         @RequestParam(required = false) BigDecimal price,
                                         @RequestParam(required = false) Integer durationMin,
                                         @RequestParam(required = false) String remark) {
        Project p = projectMapper.selectById(id);
        if (p == null || Objects.equals(p.getDeleted(), 1)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在，id=" + id);
        }
        if (price != null && price.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "价格不能为负");
        }
        if (durationMin != null && durationMin <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "时长必须大于 0 分钟");
        }
        Project update = new Project();
        update.setId(id);
        update.setPrice(price);
        update.setDurationMin(durationMin);
        update.setRemark(remark);
        projectMapper.updateById(update);
        return Result.ok(projectMapper.selectById(id));
    }

    /**
     * 重置项目耗材清单。
     *
     * <p>整单替换而不是增量改：耗材清单是「一次服务消耗什么」的完整描述，
     * 逐条增删会让调用方和数据库各持一半状态，对不上账时无从判断谁对。
     */
    @PostMapping("/projects/{id}/materials")
    public Result<List<Map<String, Object>>> setMaterials(@PathVariable Long id,
                                                          @RequestBody List<Map<String, Object>> items) {
        Project p = projectMapper.selectById(id);
        if (p == null || Objects.equals(p.getDeleted(), 1)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "项目不存在，id=" + id);
        }

        List<ProjectMaterial> rows = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> it : items) {
                Object skuRaw = it.get("skuId");
                Object qtyRaw = it.get("quantity");
                if (skuRaw == null) continue;
                Long skuId = Long.valueOf(String.valueOf(skuRaw));
                BigDecimal quantity = qtyRaw == null ? BigDecimal.ONE
                        : new BigDecimal(String.valueOf(qtyRaw));
                if (quantity.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "耗材数量必须大于 0");
                }
                ProjectMaterial pm = new ProjectMaterial();
                pm.setProjectId(id);
                pm.setSkuId(skuId);
                pm.setQuantity(quantity);
                rows.add(pm);
            }
        }

        materialMapper.delete(new LambdaQueryWrapper<ProjectMaterial>()
                .eq(ProjectMaterial::getProjectId, id));
        for (ProjectMaterial pm : rows) {
            materialMapper.insert(pm);
        }
        return Result.ok(List.of());
    }

    /** 全部卡项（含下架），带可用项目范围。 */
    @GetMapping("/cards")
    public Result<List<Map<String, Object>>> cards(@RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) Integer status) {
        LambdaQueryWrapper<Card> q = new LambdaQueryWrapper<Card>().eq(Card::getDeleted, 0);
        if (status != null) q.eq(Card::getStatus, status);
        if (keyword != null && !keyword.isBlank()) q.like(Card::getName, keyword.trim());
        q.orderByAsc(Card::getSortNo).orderByAsc(Card::getId);

        List<Card> cards = cardMapper.selectList(q);
        if (cards.isEmpty()) return Result.ok(List.of());

        List<Long> ids = cards.stream().map(Card::getId).toList();
        List<CardProject> scope = cardProjectMapper.selectList(
                new LambdaQueryWrapper<CardProject>().in(CardProject::getCardId, ids));
        Map<Long, List<CardProject>> byCard = scope.stream()
                .collect(Collectors.groupingBy(CardProject::getCardId));

        List<Long> projectIds = scope.stream().map(CardProject::getProjectId).distinct().toList();
        Map<Long, String> projectNames = projectIds.isEmpty() ? Map.of()
                : projectMapper.selectBatchIds(projectIds).stream()
                .collect(Collectors.toMap(Project::getId, Project::getName, (a, b) -> a));

        List<Map<String, Object>> data = new ArrayList<>(cards.size());
        for (Card c : cards) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", c.getId());
            m.put("name", c.getName());
            m.put("cardType", c.getCardType());
            m.put("price", c.getPrice());
            m.put("faceValue", c.getFaceValue());
            m.put("times", c.getTimes());
            m.put("validDays", c.getValidDays());
            m.put("rules", c.getRules());
            m.put("pointsEligible", c.getPointsEligible());
            m.put("commissionEligible", c.getCommissionEligible());
            m.put("status", c.getStatus());
            m.put("sortNo", c.getSortNo());

            List<Map<String, Object>> ps = new ArrayList<>();
            for (CardProject cp : byCard.getOrDefault(c.getId(), List.of())) {
                Map<String, Object> one = new HashMap<>();
                one.put("projectId", cp.getProjectId());
                one.put("projectName", projectNames.getOrDefault(cp.getProjectId(),
                        "项目 " + cp.getProjectId()));
                one.put("times", cp.getTimes());
                ps.add(one);
            }
            m.put("projects", ps);
            data.add(m);
        }
        return Result.ok(data);
    }

    /** 上下架卡项。 */
    @PostMapping("/cards/{id}/status")
    public Result<Card> cardStatus(@PathVariable Long id, @RequestParam Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "status 只能是 0（下架）或 1（上架）");
        }
        Card c = cardMapper.selectById(id);
        if (c == null || Objects.equals(c.getDeleted(), 1)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "卡项不存在，id=" + id);
        }
        Card update = new Card();
        update.setId(id);
        update.setStatus(status);
        cardMapper.updateById(update);
        return Result.ok(cardMapper.selectById(id));
    }

    /** 商品清单（含停用），耗材对话框选料用。 */
    @GetMapping("/skus")
    public Result<List<Sku>> skus() {
        return Result.ok(skuMapper.selectList(
                new LambdaQueryWrapper<Sku>().orderByAsc(Sku::getSkuName)));
    }
}
