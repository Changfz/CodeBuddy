package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.common.Result;
import com.moxi.goods.entity.GoodsCategory;
import com.moxi.goods.entity.GoodsSpu;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.GoodsCategoryMapper;
import com.moxi.goods.mapper.GoodsSpuMapper;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.system.config.UploadProperties;
import com.moxi.system.support.ImageFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 商品档案维护：分类、SPU、SKU 与主图。
 *
 * <p>挂在 {@code /admin/catalog-admin} 下，复用项目/卡项那套 {@code catalog.manage} 权限，
 * 不另开权限码——店里维护商品的还是店长这一岗。
 *
 * <p>删除一律软删（{@code deleted=1}）：历史订单、库存流水还引用着 SKU 的名字与价格，
 * 物理删掉这些记录就断链了。
 */
@RestController
@RequestMapping("/admin/catalog-admin/goods")
public class GoodsAdminController {

    private static final Logger log = LoggerFactory.getLogger(GoodsAdminController.class);

    /** 主图目录，和门店收款码分开，备份清理都好找。 */
    private static final String SUB_DIR = "goods";

    private final GoodsCategoryMapper categoryMapper;
    private final GoodsSpuMapper spuMapper;
    private final SkuMapper skuMapper;
    private final UploadProperties uploadProperties;

    public GoodsAdminController(GoodsCategoryMapper categoryMapper,
                                GoodsSpuMapper spuMapper,
                                SkuMapper skuMapper,
                                UploadProperties uploadProperties) {
        this.categoryMapper = categoryMapper;
        this.spuMapper = spuMapper;
        this.skuMapper = skuMapper;
        this.uploadProperties = uploadProperties;
    }

    /* ===================== 分类 ===================== */

    @GetMapping("/categories")
    public Result<List<GoodsCategory>> categories(@RequestParam(defaultValue = "1") Long storeId) {
        return Result.ok(categoryMapper.selectList(new LambdaQueryWrapper<GoodsCategory>()
                .eq(GoodsCategory::getStoreId, storeId)
                .eq(GoodsCategory::getDeleted, 0)
                .orderByAsc(GoodsCategory::getSortNo)
                .orderByAsc(GoodsCategory::getId)));
    }

    @PostMapping("/categories")
    public Result<GoodsCategory> createCategory(@RequestBody Map<String, Object> body) {
        Long storeId = longVal(body.get("storeId"), 1L);
        String name = strVal(body.get("name"));
        if (name == null || name.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "分类名称不能为空");
        }
        long dup = categoryMapper.selectCount(new LambdaQueryWrapper<GoodsCategory>()
                .eq(GoodsCategory::getStoreId, storeId)
                .eq(GoodsCategory::getDeleted, 0)
                .eq(GoodsCategory::getName, name));
        if (dup > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "分类名称已存在");
        }
        GoodsCategory c = new GoodsCategory();
        c.setStoreId(storeId);
        c.setName(name);
        c.setParentId(longVal(body.get("parentId"), 0L));
        c.setSortNo(intVal(body.get("sortNo"), 0));
        c.setStatus(flag(body.get("status"), 1, "状态"));
        c.setDeleted(0);
        categoryMapper.insert(c);
        log.info("新增商品分类 id={} storeId={} name={}", c.getId(), storeId, name);
        return Result.ok(c);
    }

    @PutMapping("/categories/{id}")
    public Result<GoodsCategory> updateCategory(@PathVariable Long id,
                                                @RequestBody Map<String, Object> body) {
        GoodsCategory c = requireCategory(id);
        if (body.containsKey("name")) {
            String name = strVal(body.get("name"));
            if (name == null || name.isEmpty()) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "分类名称不能为空");
            }
            long dup = categoryMapper.selectCount(new LambdaQueryWrapper<GoodsCategory>()
                    .eq(GoodsCategory::getStoreId, c.getStoreId())
                    .eq(GoodsCategory::getDeleted, 0)
                    .eq(GoodsCategory::getName, name)
                    .ne(GoodsCategory::getId, id));
            if (dup > 0) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "分类名称已存在");
            }
            c.setName(name);
        }
        if (body.containsKey("sortNo")) {
            c.setSortNo(intVal(body.get("sortNo"), c.getSortNo()));
        }
        if (body.containsKey("status")) {
            c.setStatus(flag(body.get("status"), c.getStatus(), "状态"));
        }
        categoryMapper.updateById(c);
        log.info("修改商品分类 id={} name={}", c.getId(), c.getName());
        return Result.ok(c);
    }

    @DeleteMapping("/categories/{id}")
    public Result<Boolean> deleteCategory(@PathVariable Long id) {
        GoodsCategory c = requireCategory(id);
        long used = spuMapper.selectCount(new LambdaQueryWrapper<GoodsSpu>()
                .eq(GoodsSpu::getCategoryId, id)
                .eq(GoodsSpu::getDeleted, 0));
        if (used > 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "分类下还有 " + used + " 个商品，先移走再删");
        }
        c.setDeleted(1);
        categoryMapper.updateById(c);
        log.info("删除商品分类 id={} name={}", c.getId(), c.getName());
        return Result.ok(true);
    }

    /* ===================== SPU ===================== */

    @GetMapping("/spus")
    public Result<List<Map<String, Object>>> spus(@RequestParam(required = false) String keyword,
                                                  @RequestParam(required = false) Long categoryId,
                                                  @RequestParam(required = false) Integer status,
                                                  @RequestParam(defaultValue = "1") Long storeId) {
        LambdaQueryWrapper<GoodsSpu> q = new LambdaQueryWrapper<GoodsSpu>()
                .eq(GoodsSpu::getStoreId, storeId)
                .eq(GoodsSpu::getDeleted, 0);
        if (status != null) {
            q.eq(GoodsSpu::getStatus, status);
        }
        if (categoryId != null) {
            q.eq(GoodsSpu::getCategoryId, categoryId);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            q.and(w -> w.like(GoodsSpu::getName, kw).or().like(GoodsSpu::getSubtitle, kw));
        }
        q.orderByAsc(GoodsSpu::getSortNo).orderByAsc(GoodsSpu::getId);

        List<GoodsSpu> spus = spuMapper.selectList(q);
        if (spus.isEmpty()) {
            return Result.ok(List.of());
        }

        List<Long> spuIds = spus.stream().map(GoodsSpu::getId).toList();
        List<Sku> skus = skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .in(Sku::getSpuId, spuIds)
                .eq(Sku::getDeleted, 0)
                .orderByAsc(Sku::getId));
        Map<Long, List<Sku>> skusBySpu = skus.stream()
                .collect(Collectors.groupingBy(Sku::getSpuId));

        List<Long> categoryIds = spus.stream().map(GoodsSpu::getCategoryId)
                .filter(id -> id != null && id > 0).distinct().toList();
        Map<Long, String> categoryNames = categoryIds.isEmpty() ? Map.of()
                : categoryMapper.selectBatchIds(categoryIds).stream()
                .collect(Collectors.toMap(GoodsCategory::getId, GoodsCategory::getName, (a, b) -> a));

        List<Map<String, Object>> data = new ArrayList<>();
        for (GoodsSpu spu : spus) {
            Long cid = spu.getCategoryId();
            // Map.of() 的 get(null) 会直接抛 NPE，未分类商品要先挡一下
            String categoryName = cid == null ? null : categoryNames.get(cid);
            data.add(spuView(spu, categoryName,
                    skusBySpu.getOrDefault(spu.getId(), List.of())));
        }
        return Result.ok(data);
    }

    @PostMapping("/spus")
    @Transactional(rollbackFor = Exception.class)
    public Result<Map<String, Object>> createSpu(@RequestBody Map<String, Object> body) {
        GoodsSpu spu = new GoodsSpu();
        spu.setStoreId(longVal(body.get("storeId"), 1L));
        spu.setName(requireName(body.get("name")));
        spu.setCategoryId(categoryIdOf(body.get("categoryId")));
        spu.setSubtitle(strVal(body.get("subtitle")));
        spu.setDetail(strVal(body.get("detail")));
        spu.setStatus(flag(body.get("status"), 1, "状态"));
        spu.setSortNo(intVal(body.get("sortNo"), 0));
        spu.setDeleted(0);
        spuMapper.insert(spu);

        Object rawSkus = body.get("skus");
        if (rawSkus instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    insertSku(spu.getId(), castMap(m));
                }
            }
        }
        log.info("新增商品 id={} name={}", spu.getId(), spu.getName());
        return Result.ok(spuView(spu, null, List.of()));
    }

    @PutMapping("/spus/{id}")
    public Result<Map<String, Object>> updateSpu(@PathVariable Long id,
                                                 @RequestBody Map<String, Object> body) {
        GoodsSpu spu = requireSpu(id);
        if (body.containsKey("name")) {
            spu.setName(requireName(body.get("name")));
        }
        if (body.containsKey("categoryId")) {
            spu.setCategoryId(categoryIdOf(body.get("categoryId")));
        }
        if (body.containsKey("subtitle")) {
            spu.setSubtitle(strVal(body.get("subtitle")));
        }
        if (body.containsKey("detail")) {
            spu.setDetail(strVal(body.get("detail")));
        }
        if (body.containsKey("status")) {
            spu.setStatus(flag(body.get("status"), spu.getStatus(), "状态"));
        }
        if (body.containsKey("sortNo")) {
            spu.setSortNo(intVal(body.get("sortNo"), spu.getSortNo()));
        }

        // 显式 set 每一列：updateById 会跳过 null，而这里「清空分类/清空副标题」是合法操作
        spuMapper.update(null, new UpdateWrapper<GoodsSpu>()
                .eq("id", id)
                .set("name", spu.getName())
                .set("category_id", spu.getCategoryId())
                .set("subtitle", spu.getSubtitle())
                .set("detail", spu.getDetail())
                .set("status", spu.getStatus())
                .set("sort_no", spu.getSortNo()));
        log.info("修改商品 id={} name={}", id, spu.getName());

        List<Sku> skus = skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .eq(Sku::getSpuId, id)
                .eq(Sku::getDeleted, 0)
                .orderByAsc(Sku::getId));
        return Result.ok(spuView(spu, null, skus));
    }

    @DeleteMapping("/spus/{id}")
    @Transactional(rollbackFor = Exception.class)
    public Result<Boolean> deleteSpu(@PathVariable Long id) {
        requireSpu(id);
        spuMapper.update(null, new UpdateWrapper<GoodsSpu>()
                .eq("id", id)
                .set("deleted", 1));
        // 规格跟着一起下架：只删 SPU 会让收银台/商城的 SKU 查询漏掉这些规格的归属
        skuMapper.update(null, new UpdateWrapper<Sku>()
                .eq("spu_id", id)
                .set("deleted", 1));
        log.info("删除商品 id={}", id);
        return Result.ok(true);
    }

    @PostMapping("/spus/{id}/image")
    public Result<Map<String, Object>> uploadImage(@PathVariable Long id,
                                                   @RequestParam("file") MultipartFile file) {
        GoodsSpu spu = requireSpu(id);
        String relative = ImageFiles.store(uploadProperties, SUB_DIR, "spu-" + id,
                file, "请选择商品主图");
        String old = spu.getMainImage();
        spu.setMainImage(relative);
        spuMapper.update(null, new UpdateWrapper<GoodsSpu>()
                .eq("id", id)
                .set("main_image", relative));
        // 同一毫秒连传两次会生成同名文件，此时 old 就是刚写进去的那个，照着删会把新图删掉
        if (!relative.equals(old)) {
            ImageFiles.deleteQuietly(uploadProperties, old);
        }
        log.info("更新商品主图 id={} mainImage={}", id, relative);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        data.put("mainImage", relative);
        return Result.ok(data);
    }

    /**
     * 商品主图。管理端带 JWT 取（页面用 blob 显示）；
     * 小程序走 {@code /app/catalog/goods/{id}/image} 的公开接口。
     */
    @GetMapping("/spus/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable Long id) {
        GoodsSpu spu = requireSpu(id);
        ImageFiles.Image image = ImageFiles.read(uploadProperties, spu.getMainImage());
        if (image == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)))
                .body(image.bytes());
    }

    /* ===================== SKU ===================== */

    @PostMapping("/spus/{spuId}/skus")
    public Result<Sku> createSku(@PathVariable Long spuId, @RequestBody Map<String, Object> body) {
        GoodsSpu spu = requireSpu(spuId);
        Sku sku = insertSku(spu.getId(), body);
        log.info("新增商品规格 id={} spuId={} skuName={}", sku.getId(), spu.getId(), sku.getSkuName());
        return Result.ok(sku);
    }

    @PutMapping("/skus/{id}")
    public Result<Sku> updateSku(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Sku sku = requireSku(id);
        if (body.containsKey("skuName")) {
            sku.setSkuName(requireSkuName(body.get("skuName")));
        }
        if (body.containsKey("spec")) {
            sku.setSpec(strVal(body.get("spec")));
        }
        if (body.containsKey("barcode")) {
            sku.setBarcode(barcodeOf(body.get("barcode"), id));
        }
        if (body.containsKey("price")) {
            sku.setPrice(nonNegative(body.get("price"), "售价"));
        }
        if (body.containsKey("costPrice")) {
            sku.setCostPrice(nonNegative(body.get("costPrice"), "成本价"));
        }
        if (body.containsKey("warnStock")) {
            sku.setWarnStock(nonNegativeInt(body.get("warnStock"), "预警值"));
        }
        if (body.containsKey("status")) {
            sku.setStatus(flag(body.get("status"), sku.getStatus(), "状态"));
        }
        skuMapper.update(null, new UpdateWrapper<Sku>()
                .eq("id", id)
                .set("sku_name", sku.getSkuName())
                .set("spec", sku.getSpec())
                .set("barcode", sku.getBarcode())
                .set("price", sku.getPrice())
                .set("cost_price", sku.getCostPrice())
                .set("warn_stock", sku.getWarnStock())
                .set("status", sku.getStatus()));
        log.info("修改商品规格 id={} skuName={}", id, sku.getSkuName());
        return Result.ok(sku);
    }

    @DeleteMapping("/skus/{id}")
    public Result<Boolean> deleteSku(@PathVariable Long id) {
        requireSku(id);
        skuMapper.update(null, new UpdateWrapper<Sku>()
                .eq("id", id)
                .set("deleted", 1));
        log.info("删除商品规格 id={}", id);
        return Result.ok(true);
    }

    /* ===================== 内部 ===================== */

    private Sku insertSku(Long spuId, Map<String, Object> body) {
        Sku sku = new Sku();
        sku.setSpuId(spuId);
        sku.setSkuName(requireSkuName(body.get("skuName")));
        sku.setSpec(strVal(body.get("spec")));
        sku.setBarcode(barcodeOf(body.get("barcode"), null));
        sku.setPrice(nonNegative(body.get("price"), "售价"));
        sku.setCostPrice(body.get("costPrice") == null
                ? BigDecimal.ZERO : nonNegative(body.get("costPrice"), "成本价"));
        sku.setWarnStock(body.get("warnStock") == null
                ? 0 : nonNegativeInt(body.get("warnStock"), "预警值"));
        sku.setStatus(flag(body.get("status"), 1, "状态"));
        sku.setDeleted(0);
        skuMapper.insert(sku);
        return sku;
    }

    private Map<String, Object> spuView(GoodsSpu spu, String categoryName, List<Sku> skus) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", spu.getId());
        m.put("storeId", spu.getStoreId());
        m.put("categoryId", spu.getCategoryId());
        m.put("categoryName", categoryName);
        m.put("name", spu.getName());
        m.put("subtitle", spu.getSubtitle());
        m.put("mainImage", spu.getMainImage());
        m.put("detail", spu.getDetail());
        m.put("status", spu.getStatus());
        m.put("sortNo", spu.getSortNo());
        m.put("skuCount", skus.size());
        BigDecimal min = null;
        BigDecimal max = null;
        for (Sku s : skus) {
            if (s.getPrice() == null) continue;
            if (min == null || s.getPrice().compareTo(min) < 0) min = s.getPrice();
            if (max == null || s.getPrice().compareTo(max) > 0) max = s.getPrice();
        }
        m.put("minPrice", min);
        m.put("maxPrice", max);
        m.put("skus", skus.stream().map(this::skuView).toList());
        return m;
    }

    private Map<String, Object> skuView(Sku s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.getId());
        m.put("spuId", s.getSpuId());
        m.put("skuName", s.getSkuName());
        m.put("spec", s.getSpec());
        m.put("barcode", s.getBarcode());
        m.put("price", s.getPrice());
        m.put("costPrice", s.getCostPrice());
        m.put("warnStock", s.getWarnStock());
        m.put("status", s.getStatus());
        return m;
    }

    private GoodsCategory requireCategory(Long id) {
        GoodsCategory c = categoryMapper.selectById(id);
        if (c == null || Integer.valueOf(1).equals(c.getDeleted())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分类不存在，id=" + id);
        }
        return c;
    }

    private GoodsSpu requireSpu(Long id) {
        GoodsSpu spu = spuMapper.selectById(id);
        if (spu == null || Integer.valueOf(1).equals(spu.getDeleted())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "商品不存在，id=" + id);
        }
        return spu;
    }

    private Sku requireSku(Long id) {
        Sku sku = skuMapper.selectById(id);
        if (sku == null || Integer.valueOf(1).equals(sku.getDeleted())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "规格不存在，id=" + id);
        }
        return sku;
    }

    private Long categoryIdOf(Object v) {
        Long id = longVal(v, 0L);
        if (id == null || id <= 0) {
            return 0L;
        }
        GoodsCategory c = categoryMapper.selectById(id);
        if (c == null || Integer.valueOf(1).equals(c.getDeleted())) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "商品分类不存在");
        }
        return id;
    }

    private String barcodeOf(Object v, Long selfId) {
        String barcode = strVal(v);
        if (barcode == null || barcode.isEmpty()) {
            // 空串会撞唯一索引，空条码统一存 null
            return null;
        }
        List<Sku> hits = skuMapper.selectList(new LambdaQueryWrapper<Sku>()
                .eq(Sku::getBarcode, barcode));
        for (Sku hit : hits) {
            if (selfId == null || !Objects.equals(hit.getId(), selfId)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "条码已被其他规格使用：" + barcode);
            }
        }
        return barcode;
    }

    private static String requireName(Object v) {
        String name = strVal(v);
        if (name == null || name.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "商品名称不能为空");
        }
        return name;
    }

    private static String requireSkuName(Object v) {
        String name = strVal(v);
        if (name == null || name.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "规格名称不能为空");
        }
        return name;
    }

    private static BigDecimal nonNegative(Object v, String label) {
        BigDecimal d = decVal(v, BigDecimal.ZERO);
        if (d == null || d.signum() < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, label + "不能为负");
        }
        return d;
    }

    private static Integer nonNegativeInt(Object v, String label) {
        Integer n = intVal(v, 0);
        if (n == null || n < 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, label + "不能为负");
        }
        return n;
    }

    private static Integer flag(Object v, Integer def, String label) {
        Integer n = intVal(v, def);
        if (n == null || (n != 0 && n != 1)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, label + "只能是 0 或 1");
        }
        return n;
    }

    private static String strVal(Object v) {
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static Long longVal(Object v, Long def) {
        if (v == null || String.valueOf(v).isBlank()) return def;
        try {
            return Long.valueOf(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "数字格式不对：" + v);
        }
    }

    private static Integer intVal(Object v, Integer def) {
        if (v == null || String.valueOf(v).isBlank()) return def;
        try {
            return new BigDecimal(String.valueOf(v).trim()).intValue();
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "数字格式不对：" + v);
        }
    }

    private static BigDecimal decVal(Object v, BigDecimal def) {
        if (v == null || String.valueOf(v).isBlank()) return def;
        try {
            return new BigDecimal(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "金额格式不对：" + v);
        }
    }

    private static Map<String, Object> castMap(Map<?, ?> raw) {
        Map<String, Object> m = new LinkedHashMap<>();
        raw.forEach((k, v) -> m.put(String.valueOf(k), v));
        return m;
    }
}
