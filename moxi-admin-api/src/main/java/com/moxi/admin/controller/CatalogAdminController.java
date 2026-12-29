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
import com.moxi.goods.enums.CardType;
import com.moxi.goods.mapper.CardMapper;
import com.moxi.goods.mapper.CardProjectMapper;
import com.moxi.goods.mapper.ProjectMapper;
import com.moxi.goods.mapper.ProjectMaterialMapper;
import com.moxi.goods.mapper.SkuMapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

    private static final Logger log = LoggerFactory.getLogger(CatalogAdminController.class);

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

    /** 新建项目。建完再到详情抽屉里配耗材。 */
    @PostMapping("/projects")
    public Result<Project> projectCreate(@RequestBody Map<String, Object> body) {
        String name = str(body.get("name"));
        if (name == null || name.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "项目名称不能为空");
        }
        BigDecimal price = decimal(body.get("price"), BigDecimal.ZERO);
        if (price.signum() < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "价格不能为负");
        }
        Integer durationMin = integer(body.get("durationMin"), 60);
        if (durationMin == null || durationMin <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "时长必须大于 0 分钟");
        }
        Project p = new Project();
        p.setStoreId(longVal(body.get("storeId"), 1L));
        p.setName(name);
        p.setCategory(str(body.get("category")));
        p.setPrice(price);
        p.setDurationMin(durationMin);
        p.setPointsEligible(flag(body.get("pointsEligible"), 1, "积分"));
        p.setCommissionEligible(flag(body.get("commissionEligible"), 1, "提成"));
        p.setStatus(flag(body.get("status"), 1, "状态"));
        p.setRemark(str(body.get("remark")));
        p.setDeleted(0);
        projectMapper.insert(p);
        log.info("新增项目 id={} name={} price={}", p.getId(), p.getName(), p.getPrice());
        return Result.ok(p);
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
        log.info("项目上下架 id={} status={}", id, status);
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
        log.info("修改项目 id={} price={} durationMin={}", id, price, durationMin);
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
        log.info("重置项目耗材清单 projectId={} rows={}", id, rows.size());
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
        log.info("卡项上下架 id={} status={}", id, status);
        return Result.ok(cardMapper.selectById(id));
    }

    /** 新建卡项，可同时配好可用项目范围。 */
    @PostMapping("/cards")
    @Transactional(rollbackFor = Exception.class)
    public Result<Card> cardCreate(@RequestBody Map<String, Object> body) {
        Card c = new Card();
        c.setStoreId(longVal(body.get("storeId"), 1L));
        c.setName(requireText(body.get("name"), "卡项名称不能为空"));
        c.setCardType(parseCardType(body.get("cardType")));
        c.setPrice(nonNegDecimal(body.get("price"), "售价"));
        c.setFaceValue(nonNegDecimal(body.get("faceValue"), "面值"));
        c.setTimes(nonNegInt(body.get("times"), "次数"));
        if (CardType.TIMES.name().equals(c.getCardType()) && c.getTimes() <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "次卡次数必须大于 0");
        }
        c.setValidDays(nonNegInt(body.get("validDays"), "有效期"));
        c.setRules(str(body.get("rules")));
        c.setPointsEligible(flag(body.get("pointsEligible"), 1, "积分"));
        c.setCommissionEligible(flag(body.get("commissionEligible"), 1, "提成"));
        c.setStatus(flag(body.get("status"), 1, "状态"));
        c.setSortNo(integer(body.get("sortNo"), 0));
        c.setDeleted(0);
        cardMapper.insert(c);
        replaceCardScope(c.getId(), body.get("projects"));
        log.info("新增卡项 id={} name={} cardType={}", c.getId(), c.getName(), c.getCardType());
        return Result.ok(c);
    }

    /**
     * 改卡项基本信息；body 里带 projects 时同时重置可用项目范围。
     * 范围整单替换，和项目耗材清单同一个思路：调用方给完整的一份，库里才没有半截状态。
     */
    @PostMapping("/cards/{id}")
    @Transactional(rollbackFor = Exception.class)
    public Result<Card> cardUpdate(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Card c = cardMapper.selectById(id);
        if (c == null || Objects.equals(c.getDeleted(), 1)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "卡项不存在，id=" + id);
        }
        if (body.containsKey("name")) c.setName(requireText(body.get("name"), "卡项名称不能为空"));
        if (body.containsKey("cardType")) c.setCardType(parseCardType(body.get("cardType")));
        if (body.containsKey("price")) c.setPrice(nonNegDecimal(body.get("price"), "售价"));
        if (body.containsKey("faceValue")) c.setFaceValue(nonNegDecimal(body.get("faceValue"), "面值"));
        if (body.containsKey("times")) c.setTimes(nonNegInt(body.get("times"), "次数"));
        if (CardType.TIMES.name().equals(c.getCardType()) && c.getTimes() != null && c.getTimes() <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "次卡次数必须大于 0");
        }
        if (body.containsKey("validDays")) c.setValidDays(nonNegInt(body.get("validDays"), "有效期"));
        if (body.containsKey("rules")) c.setRules(str(body.get("rules")));
        if (body.containsKey("pointsEligible")) c.setPointsEligible(flag(body.get("pointsEligible"), 1, "积分"));
        if (body.containsKey("commissionEligible")) c.setCommissionEligible(flag(body.get("commissionEligible"), 1, "提成"));
        if (body.containsKey("status")) c.setStatus(flag(body.get("status"), 1, "状态"));
        if (body.containsKey("sortNo")) c.setSortNo(integer(body.get("sortNo"), 0));

        // 显式 set 每一列：updateById 会跳过 null，而「清空 rules」是合法操作
        cardMapper.update(null, new UpdateWrapper<Card>()
                .eq("id", id)
                .set("name", c.getName())
                .set("card_type", c.getCardType())
                .set("price", c.getPrice())
                .set("face_value", c.getFaceValue())
                .set("times", c.getTimes())
                .set("valid_days", c.getValidDays())
                .set("rules", c.getRules())
                .set("points_eligible", c.getPointsEligible())
                .set("commission_eligible", c.getCommissionEligible())
                .set("status", c.getStatus())
                .set("sort_no", c.getSortNo()));

        if (body.containsKey("projects")) {
            replaceCardScope(id, body.get("projects"));
        }
        log.info("修改卡项 id={} name={}", id, c.getName());
        return Result.ok(c);
    }

    /** 商品清单（含停用），耗材对话框选料用。 */
    @GetMapping("/skus")
    public Result<List<Sku>> skus() {
        return Result.ok(skuMapper.selectList(
                new LambdaQueryWrapper<Sku>()
                        .eq(Sku::getDeleted, 0)
                        .orderByAsc(Sku::getSkuName)));
    }

    /* ===================== 内部 ===================== */

    private void replaceCardScope(Long cardId, Object raw) {
        if (raw == null) return;
        if (!(raw instanceof List<?> list)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "卡项可用项目格式不对");
        }
        List<CardProject> rows = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "卡项可用项目格式不对");
            }
            Long projectId = longVal(m.get("projectId"), null);
            if (projectId == null) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "可用项目缺少项目 id");
            }
            if (!seen.add(projectId)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "同一项目不能重复配置");
            }
            Project p = projectMapper.selectById(projectId);
            if (p == null || Objects.equals(p.getDeleted(), 1)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "项目不存在，id=" + projectId);
            }
            Integer times = integer(m.get("times"), 0);
            if (times == null || times < 0) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "项目次数不能为负");
            }
            CardProject cp = new CardProject();
            cp.setCardId(cardId);
            cp.setProjectId(projectId);
            cp.setTimes(times);
            rows.add(cp);
        }
        cardProjectMapper.delete(new LambdaQueryWrapper<CardProject>()
                .eq(CardProject::getCardId, cardId));
        for (CardProject cp : rows) {
            cardProjectMapper.insert(cp);
        }
    }

    private static String parseCardType(Object v) {
        String raw = str(v);
        if (raw == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "卡项类型不能为空");
        }
        try {
            return CardType.valueOf(raw).name();
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "卡项类型只能是 TIMES、STORED 或 PACKAGE");
        }
    }

    private static String str(Object v) {
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static String requireText(Object v, String message) {
        String s = str(v);
        if (s == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, message);
        }
        return s;
    }

    private static Long longVal(Object v, Long def) {
        if (v == null || String.valueOf(v).isBlank()) return def;
        try {
            return Long.valueOf(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "数字格式不对：" + v);
        }
    }

    private static Integer integer(Object v, Integer def) {
        if (v == null || String.valueOf(v).isBlank()) return def;
        try {
            return new BigDecimal(String.valueOf(v).trim()).intValue();
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "数字格式不对：" + v);
        }
    }

    private static BigDecimal decimal(Object v, BigDecimal def) {
        if (v == null || String.valueOf(v).isBlank()) return def;
        try {
            return new BigDecimal(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "金额格式不对：" + v);
        }
    }

    private static Integer flag(Object v, Integer def, String label) {
        Integer n = integer(v, def);
        if (n == null || (n != 0 && n != 1)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, label + "只能是 0 或 1");
        }
        return n;
    }

    private static BigDecimal nonNegDecimal(Object v, String label) {
        BigDecimal d = decimal(v, BigDecimal.ZERO);
        if (d == null || d.signum() < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, label + "不能为负");
        }
        return d;
    }

    private static Integer nonNegInt(Object v, String label) {
        Integer n = integer(v, 0);
        if (n == null || n < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, label + "不能为负");
        }
        return n;
    }
}
