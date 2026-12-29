package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.GoodsCategory;
import com.moxi.goods.entity.GoodsSpu;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.GoodsCategoryMapper;
import com.moxi.goods.mapper.GoodsSpuMapper;
import com.moxi.goods.mapper.SkuMapper;
import com.moxi.system.config.UploadProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 商品分类、SPU、SKU 管理端维护。 */
class GoodsAdminControllerTest {

    private final GoodsCategoryMapper categoryMapper = mock(GoodsCategoryMapper.class);
    private final GoodsSpuMapper spuMapper = mock(GoodsSpuMapper.class);
    private final SkuMapper skuMapper = mock(SkuMapper.class);
    private final UploadProperties uploadProperties = new UploadProperties();

    private final GoodsAdminController controller = new GoodsAdminController(
            categoryMapper, spuMapper, skuMapper, uploadProperties);

    @BeforeAll
    static void primeTableInfo() {
        var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                assistant, GoodsCategory.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                assistant, GoodsSpu.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                assistant, Sku.class);
    }

    private GoodsCategory category(Long id, String name) {
        GoodsCategory c = new GoodsCategory();
        c.setId(id);
        c.setStoreId(1L);
        c.setName(name);
        c.setDeleted(0);
        c.setStatus(1);
        return c;
    }

    private GoodsSpu spu(Long id, String name) {
        GoodsSpu s = new GoodsSpu();
        s.setId(id);
        s.setStoreId(1L);
        s.setName(name);
        s.setStatus(1);
        s.setDeleted(0);
        return s;
    }

    private Sku sku(Long id, Long spuId, String name) {
        Sku s = new Sku();
        s.setId(id);
        s.setSpuId(spuId);
        s.setSkuName(name);
        s.setPrice(new BigDecimal("10"));
        s.setStatus(1);
        s.setDeleted(0);
        return s;
    }

    /* ---------- 分类 ---------- */

    @Test
    void createCategoryRejectsBlankName() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.createCategory(Map.of("name", "  ")));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        verify(categoryMapper, never()).insert(any(GoodsCategory.class));
    }

    @Test
    void createCategoryRejectsDuplicateName() {
        when(categoryMapper.selectCount(any())).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.createCategory(Map.of("name", "艾制品")));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("已存在"));
        verify(categoryMapper, never()).insert(any(GoodsCategory.class));
    }

    @Test
    void createCategoryInsertsWithDefaults() {
        when(categoryMapper.selectCount(any())).thenReturn(0L);

        GoodsCategory c = controller.createCategory(Map.of("name", "艾制品")).getData();

        assertEquals(1L, c.getStoreId());
        assertEquals("艾制品", c.getName());
        assertEquals(0L, c.getParentId());
        assertEquals(0, c.getSortNo());
        assertEquals(1, c.getStatus());
        assertEquals(0, c.getDeleted());
        verify(categoryMapper).insert(any(GoodsCategory.class));
    }

    @Test
    void deleteCategoryBlockedWhenProductsStillUseIt() {
        when(categoryMapper.selectById(1L)).thenReturn(category(1L, "艾制品"));
        when(spuMapper.selectCount(any())).thenReturn(3L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.deleteCategory(1L));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("3"));
        verify(categoryMapper, never()).updateById(any(GoodsCategory.class));
    }

    @Test
    void deleteCategorySoftDeletes() {
        when(categoryMapper.selectById(1L)).thenReturn(category(1L, "艾制品"));
        when(spuMapper.selectCount(any())).thenReturn(0L);

        assertTrue(controller.deleteCategory(1L).getData());
        verify(categoryMapper).updateById(argThat((GoodsCategory c) ->
                c.getId().equals(1L) && c.getDeleted().equals(1)));
    }

    @Test
    void deleteMissingCategoryIsNotFound() {
        when(categoryMapper.selectById(9L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.deleteCategory(9L));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
    }

    /* ---------- SPU ---------- */

    @Test
    void createSpuRejectsBlankName() {
        assertThrows(BusinessException.class, () -> controller.createSpu(Map.of("name", "")));
        verify(spuMapper, never()).insert(any(GoodsSpu.class));
    }

    @Test
    void createSpuRejectsMissingCategory() {
        when(categoryMapper.selectById(2L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.createSpu(Map.of("name", "艾条", "categoryId", 2)));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        verify(spuMapper, never()).insert(any(GoodsSpu.class));
    }

    @Test
    void createSpuInsertsNestedSkus() {
        doAnswer(inv -> {
            GoodsSpu s = inv.getArgument(0);
            s.setId(8L);
            return 1;
        }).when(spuMapper).insert(any(GoodsSpu.class));
        when(categoryMapper.selectById(2L)).thenReturn(category(2L, "艾制品"));

        var created = controller.createSpu(Map.of(
                "name", "艾条",
                "categoryId", 2,
                "subtitle", "三年陈",
                "skus", List.of(Map.of(
                        "skuName", "艾条 10 支装",
                        "price", "58",
                        "costPrice", "20",
                        "warnStock", 10)))).getData();

        assertEquals(8L, created.get("id"));
        assertEquals("艾条", created.get("name"));
        verify(skuMapper).insert(argThat((Sku s) ->
                s.getSpuId().equals(8L)
                        && s.getSkuName().equals("艾条 10 支装")
                        && s.getPrice().compareTo(new BigDecimal("58")) == 0
                        && s.getCostPrice().compareTo(new BigDecimal("20")) == 0
                        && s.getWarnStock().equals(10)
                        && s.getDeleted().equals(0)));
    }

    @Test
    void createSpuRejectsSkuWithNegativePrice() {
        doAnswer(inv -> {
            GoodsSpu s = inv.getArgument(0);
            s.setId(8L);
            return 1;
        }).when(spuMapper).insert(any(GoodsSpu.class));

        assertThrows(BusinessException.class, () -> controller.createSpu(Map.of(
                "name", "艾条",
                "skus", List.of(Map.of("skuName", "10 支装", "price", "-1")))));
        verify(skuMapper, never()).insert(any(Sku.class));
    }

    @Test
    void spusIncludeDisabledAndCarrySkuRange() {
        when(spuMapper.selectList(any())).thenReturn(List.of(spu(1L, "艾条"), spu(2L, "艾柱")));
        Sku a = sku(10L, 1L, "10 支装");
        a.setPrice(new BigDecimal("58"));
        Sku b = sku(11L, 1L, "20 支装");
        b.setPrice(new BigDecimal("108"));
        when(skuMapper.selectList(any())).thenReturn(List.of(a, b));
        when(categoryMapper.selectBatchIds(any())).thenReturn(List.of());

        var rows = controller.spus(null, null, null, 1L).getData();

        assertEquals(2, rows.size());
        Map<String, Object> first = rows.get(0);
        assertEquals(2, first.get("skuCount"));
        assertEquals(0, new BigDecimal("58").compareTo((BigDecimal) first.get("minPrice")));
        assertEquals(0, new BigDecimal("108").compareTo((BigDecimal) first.get("maxPrice")));
        // 列表查询不能按 status 过滤，管理页要看得见下架的
        verify(spuMapper).selectList(argThat((Wrapper<GoodsSpu> q) ->
                !q.getSqlSegment().toLowerCase().contains("status")));
    }

    @Test
    void emptySpuListSkipsChildQueries() {
        when(spuMapper.selectList(any())).thenReturn(List.of());

        assertTrue(controller.spus(null, null, null, 1L).getData().isEmpty());
        verifyNoInteractions(skuMapper, categoryMapper);
    }

    @Test
    void deleteSpuSoftDeletesSpuAndSkus() {
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, "艾条"));

        assertTrue(controller.deleteSpu(1L).getData());
        verify(spuMapper).update(isNull(), any());
        verify(skuMapper).update(isNull(), any());
    }

    @Test
    void updateSpuMissingIsNotFound() {
        when(spuMapper.selectById(9L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.updateSpu(9L, Map.of("name", "新名字")));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
    }

    /* ---------- SKU ---------- */

    @Test
    void createSkuRejectsDuplicateBarcode() {
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, "艾条"));
        when(skuMapper.selectList(any())).thenReturn(List.of(sku(10L, 1L, "10 支装")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.createSku(1L, Map.of(
                        "skuName", "20 支装", "price", "108", "barcode", "6901234567890")));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        assertTrue(ex.getMessage().contains("条码"));
        verify(skuMapper, never()).insert(any(Sku.class));
    }

    @Test
    void createSkuStoresNullForBlankBarcode() {
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, "艾条"));

        Sku created = controller.createSku(1L, Map.of(
                "skuName", "20 支装", "price", "108", "barcode", "  ")).getData();

        // 空串会撞唯一索引，统一存 null
        assertNull(created.getBarcode());
        assertEquals(0, new BigDecimal("108").compareTo(created.getPrice()));
        assertEquals(0, BigDecimal.ZERO.compareTo(created.getCostPrice()));
        verify(skuMapper).insert(any(Sku.class));
    }

    @Test
    void updateSkuMissingIsNotFound() {
        when(skuMapper.selectById(9L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.updateSku(9L, Map.of("skuName", "新规格")));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
        verify(skuMapper, never()).update(any(), any());
    }

    @Test
    void deleteSkuSoftDeletes() {
        when(skuMapper.selectById(10L)).thenReturn(sku(10L, 1L, "10 支装"));

        assertTrue(controller.deleteSku(10L).getData());
        verify(skuMapper).update(isNull(), any());
    }

    /* ---------- 主图 ---------- */

    @Test
    void uploadImageStoresFileAndDeletesOldOne(@TempDir Path dir) throws Exception {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        GoodsAdminController ctl = new GoodsAdminController(
                categoryMapper, spuMapper, skuMapper, props);
        GoodsSpu s = spu(1L, "艾条");
        s.setMainImage("goods/old.png");
        when(spuMapper.selectById(1L)).thenReturn(s);
        Path goodsDir = Files.createDirectories(dir.resolve("goods"));
        Files.write(goodsDir.resolve("old.png"), "old".getBytes(StandardCharsets.UTF_8));

        var file = new MockMultipartFile("file", "new.png", "image/png",
                "new-bytes".getBytes(StandardCharsets.UTF_8));
        var out = ctl.uploadImage(1L, file).getData();

        String relative = (String) out.get("mainImage");
        assertNotNull(relative);
        assertTrue(relative.startsWith("goods/spu-1-"));
        assertTrue(Files.exists(dir.resolve(relative)));
        // 旧图被清掉，不留垃圾文件
        assertFalse(Files.exists(goodsDir.resolve("old.png")));
        verify(spuMapper).update(isNull(), any());
    }

    @Test
    void uploadImageRejectsNonImage(@TempDir Path dir) {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        GoodsAdminController ctl = new GoodsAdminController(
                categoryMapper, spuMapper, skuMapper, props);
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, "艾条"));
        var file = new MockMultipartFile("file", "evil.svg", "image/svg+xml",
                "<svg/>".getBytes(StandardCharsets.UTF_8));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> ctl.uploadImage(1L, file));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        verify(spuMapper, never()).update(any(), any());
    }

    @Test
    void adminImageReturns404WithoutFile(@TempDir Path dir) {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        GoodsAdminController ctl = new GoodsAdminController(
                categoryMapper, spuMapper, skuMapper, props);
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, "艾条"));

        assertEquals(404, ctl.image(1L).getStatusCode().value());
    }
}
