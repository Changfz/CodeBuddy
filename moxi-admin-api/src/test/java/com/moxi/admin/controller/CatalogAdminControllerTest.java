package com.moxi.admin.controller;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.goods.entity.Card;
import com.moxi.goods.entity.Project;
import com.moxi.goods.entity.ProjectMaterial;
import com.moxi.goods.entity.Sku;
import com.moxi.goods.mapper.CardMapper;
import com.moxi.goods.mapper.CardProjectMapper;
import com.moxi.goods.mapper.ProjectMapper;
import com.moxi.goods.mapper.ProjectMaterialMapper;
import com.moxi.goods.mapper.SkuMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/** 项目与卡项的配置维护：上下架、改价、耗材清单。 */
class CatalogAdminControllerTest {

    /**
     * LambdaQueryWrapper 的字段名解析依赖 MyBatis-Plus 的表信息缓存，
     * 纯单测里没有启动容器，得手工灌一次，否则 getSqlSegment 会抛
     * 「can not find lambda cache for this entity」。
     */
    @BeforeAll
    static void primeTableInfo() {
        var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, Sku.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, Project.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, Card.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant,
                com.moxi.goods.entity.CardProject.class);
    }

    private final ProjectMapper projectMapper = mock(ProjectMapper.class);
    private final CardMapper cardMapper = mock(CardMapper.class);
    private final ProjectMaterialMapper materialMapper = mock(ProjectMaterialMapper.class);
    private final CardProjectMapper cardProjectMapper = mock(CardProjectMapper.class);
    private final SkuMapper skuMapper = mock(SkuMapper.class);

    private final CatalogAdminController controller = new CatalogAdminController(
            projectMapper, cardMapper, materialMapper, cardProjectMapper, skuMapper);

    private Project project(Long id) {
        Project p = new Project();
        p.setId(id);
        p.setName("经络推拿（单次）");
        p.setCategory("推拿");
        p.setPrice(new BigDecimal("168.00"));
        p.setDurationMin(60);
        p.setPointsEligible(1);
        p.setCommissionEligible(1);
        p.setStatus(1);
        p.setDeleted(0);
        return p;
    }

    /* ---------- 项目列表 ---------- */

    @Test
    void projectsCarryMaterialNames() {
        when(projectMapper.selectList(any())).thenReturn(List.of(project(7L)));

        ProjectMaterial pm = new ProjectMaterial();
        pm.setProjectId(7L);
        pm.setSkuId(3L);
        pm.setQuantity(new BigDecimal("2"));
        when(materialMapper.selectList(any())).thenReturn(List.of(pm));

        Sku sku = new Sku();
        sku.setId(3L);
        sku.setSkuName("艾条 10 支装");
        when(skuMapper.selectBatchIds(anyList())).thenReturn(List.of(sku));

        var rows = controller.projects(null, null).getData();

        assertEquals(1, rows.size());
        @SuppressWarnings("unchecked")
        var mats = (List<Map<String, Object>>) rows.get(0).get("materials");
        assertEquals(1, mats.size());
        // 耗材名要能直接显示，不能只剩一个 skuId
        assertEquals("艾条 10 支装", mats.get(0).get("skuName"));
        assertEquals(new BigDecimal("2"), mats.get(0).get("quantity"));
    }

    @Test
    void missingMaterialNameFallsBackToId() {
        when(projectMapper.selectList(any())).thenReturn(List.of(project(7L)));

        ProjectMaterial pm = new ProjectMaterial();
        pm.setProjectId(7L);
        pm.setSkuId(99L);
        when(materialMapper.selectList(any())).thenReturn(List.of(pm));
        // 商品被删了也要能显示，否则整页报错
        when(skuMapper.selectBatchIds(anyList())).thenReturn(List.of());

        @SuppressWarnings("unchecked")
        var mats = (List<Map<String, Object>>) controller.projects(null, null).getData()
                .get(0).get("materials");

        assertEquals("商品 99", mats.get(0).get("skuName"));
    }

    @Test
    void emptyProjectListSkipsChildQueries() {
        when(projectMapper.selectList(any())).thenReturn(List.of());

        assertTrue(controller.projects(null, null).getData().isEmpty());
        // 没有项目就不该再去查耗材和商品
        verifyNoInteractions(materialMapper, skuMapper);
    }

    /* ---------- 上下架 ---------- */

    @Test
    void statusRejectsValuesOtherThanZeroOrOne() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.projectStatus(7L, 2));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        verify(projectMapper, never()).updateById(any(Project.class));
    }

    @Test
    void statusRejectsNull() {
        assertThrows(BusinessException.class, () -> controller.projectStatus(7L, null));
    }

    @Test
    void statusOnMissingProjectIsNotFound() {
        when(projectMapper.selectById(7L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.projectStatus(7L, 0));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
    }

    @Test
    void statusOnSoftDeletedProjectIsNotFound() {
        Project deleted = project(7L);
        deleted.setDeleted(1);
        when(projectMapper.selectById(7L)).thenReturn(deleted);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.projectStatus(7L, 0));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
    }

    @Test
    void statusUpdatesOnlyStatusField() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        controller.projectStatus(7L, 0);

        verify(projectMapper).updateById(argThat((Project p) ->
                p.getId().equals(7L) && p.getStatus() == 0 && p.getPrice() == null));
    }

    /* ---------- 改价 ---------- */

    @Test
    void negativePriceIsRejected() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.projectUpdate(7L, new BigDecimal("-1"), null, null));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
    }

    @Test
    void zeroDurationIsRejected() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        assertThrows(BusinessException.class,
                () -> controller.projectUpdate(7L, null, 0, null));
    }

    @Test
    void zeroPriceIsAllowed() {
        // 免费体验项目是正常业务，只有负数才拦
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        assertDoesNotThrow(() -> controller.projectUpdate(7L, BigDecimal.ZERO, null, null));
    }

    /* ---------- 耗材清单 ---------- */

    @Test
    void materialsAreReplacedNotAppended() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        List<Map<String, Object>> items = new ArrayList<>();
        items.add(Map.of("skuId", 3, "quantity", "1.5"));

        controller.setMaterials(7L, items);

        // 先清空再插入，避免同一耗材出现两行
        var order = inOrder(materialMapper);
        order.verify(materialMapper).delete(any());
        order.verify(materialMapper).insert(argThat((ProjectMaterial pm) ->
                pm.getProjectId().equals(7L)
                        && pm.getSkuId().equals(3L)
                        && pm.getQuantity().compareTo(new BigDecimal("1.5")) == 0));
    }

    @Test
    void emptyListClearsAllMaterials() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        controller.setMaterials(7L, List.of());

        verify(materialMapper).delete(any());
        verify(materialMapper, never()).insert(any(ProjectMaterial.class));
    }

    @Test
    void zeroQuantityMaterialIsRejected() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        List<Map<String, Object>> items = new ArrayList<>();
        items.add(Map.of("skuId", 3, "quantity", "0"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.setMaterials(7L, items));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        // 校验先于删除，否则清单会被清空却插不回去
        verify(materialMapper, never()).delete(any());
    }

    @Test
    void itemWithoutSkuIdIsSkipped() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        List<Map<String, Object>> items = new ArrayList<>();
        items.add(Map.of("quantity", "1"));

        controller.setMaterials(7L, items);

        verify(materialMapper).delete(any());
        verify(materialMapper, never()).insert(any(ProjectMaterial.class));
    }

    @Test
    void materialsOnMissingProjectIsNotFound() {
        when(projectMapper.selectById(7L)).thenReturn(null);

        assertThrows(BusinessException.class, () -> controller.setMaterials(7L, List.of()));
        verify(materialMapper, never()).delete(any());
    }

    /* ---------- 卡项 ---------- */

    @Test
    void cardsCarryProjectScopeNames() {
        Card c = new Card();
        c.setId(5L);
        c.setName("艾灸 10 次卡");
        c.setCardType("TIMES");
        c.setTimes(10);
        c.setDeleted(0);
        c.setStatus(1);
        when(cardMapper.selectList(any())).thenReturn(List.of(c));

        var cp = new com.moxi.goods.entity.CardProject();
        cp.setCardId(5L);
        cp.setProjectId(7L);
        cp.setTimes(10);
        when(cardProjectMapper.selectList(any())).thenReturn(List.of(cp));
        when(projectMapper.selectBatchIds(anyList())).thenReturn(List.of(project(7L)));

        @SuppressWarnings("unchecked")
        var ps = (List<Map<String, Object>>) controller.cards(null, null).getData()
                .get(0).get("projects");

        assertEquals("经络推拿（单次）", ps.get(0).get("projectName"));
    }

    @Test
    void cardStatusRejectsInvalidValue() {
        assertThrows(BusinessException.class, () -> controller.cardStatus(5L, 9));
        verify(cardMapper, never()).updateById(any(Card.class));
    }

    @Test
    void cardStatusOnMissingCardIsNotFound() {
        when(cardMapper.selectById(5L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.cardStatus(5L, 1));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
    }

    /* ---------- 商品清单 ---------- */

    @Test
    void skusIncludeDisabledProducts() {
        // 耗材对话框要能选到已停用的商品（旧项目还在消耗它），
        // 所以这里不能像库存总览那样按 status 过滤
        when(skuMapper.selectList(any())).thenReturn(List.of());

        controller.skus();

        verify(skuMapper).selectList(argThat((Wrapper<Sku> q) ->
                !q.getSqlSegment().toLowerCase().contains("status")));
    }

    /* ---------- 新建项目 ---------- */

    @Test
    void projectCreateRejectsBlankName() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.projectCreate(Map.of("name", "  ")));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        verify(projectMapper, never()).insert(any(Project.class));
    }

    @Test
    void projectCreateRejectsNonPositiveDuration() {
        assertThrows(BusinessException.class, () -> controller.projectCreate(
                Map.of("name", "肩颈艾灸", "durationMin", 0)));
        verify(projectMapper, never()).insert(any(Project.class));
    }

    @Test
    void projectCreateInsertsWithDefaults() {
        var created = controller.projectCreate(Map.of(
                "name", "肩颈艾灸", "category", "艾灸",
                "price", "128.50", "durationMin", "45")).getData();

        assertNotNull(created);
        assertEquals("肩颈艾灸", created.getName());
        assertEquals("艾灸", created.getCategory());
        assertEquals(0, new BigDecimal("128.50").compareTo(created.getPrice()));
        assertEquals(45, created.getDurationMin());
        assertEquals(1, created.getPointsEligible());
        assertEquals(1, created.getCommissionEligible());
        assertEquals(1, created.getStatus());
        assertEquals(0, created.getDeleted());
        verify(projectMapper).insert(any(Project.class));
    }

    /* ---------- 新建/修改卡项 ---------- */

    @Test
    void cardCreateRejectsTimesCardWithoutTimes() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.cardCreate(Map.of("name", "10 次卡", "cardType", "TIMES", "times", 0)));
        assertEquals(ErrorCode.PARAM_ERROR.getCode(), ex.getCode());
        verify(cardMapper, never()).insert(any(Card.class));
    }

    @Test
    void cardCreateRejectsUnknownCardType() {
        assertThrows(BusinessException.class, () -> controller.cardCreate(
                Map.of("name", "奇怪的卡", "cardType", "FOO")));
        verify(cardMapper, never()).insert(any(Card.class));
    }

    @Test
    void cardCreateSavesScopeRows() {
        when(projectMapper.selectById(7L)).thenReturn(project(7L));
        doAnswer(inv -> {
            Card c = inv.getArgument(0);
            c.setId(11L);
            return 1;
        }).when(cardMapper).insert(any(Card.class));

        var created = controller.cardCreate(Map.of(
                "name", "10 次卡", "cardType", "TIMES", "price", "980",
                "times", 10, "validDays", 365,
                "projects", List.of(Map.of("projectId", 7, "times", 5)))).getData();

        assertEquals(11L, created.getId());
        assertEquals("TIMES", created.getCardType());
        verify(cardProjectMapper).insert(argThat((com.moxi.goods.entity.CardProject cp) ->
                cp.getCardId().equals(11L) && cp.getProjectId().equals(7L)
                        && cp.getTimes().equals(5)));
    }

    @Test
    void cardCreateRejectsMissingProjectInScope() {
        when(projectMapper.selectById(7L)).thenReturn(null);
        doAnswer(inv -> {
            Card c = inv.getArgument(0);
            c.setId(11L);
            return 1;
        }).when(cardMapper).insert(any(Card.class));

        assertThrows(BusinessException.class, () -> controller.cardCreate(Map.of(
                "name", "10 次卡", "cardType", "TIMES", "times", 10,
                "projects", List.of(Map.of("projectId", 7, "times", 5)))));
        verify(cardProjectMapper, never()).insert(any(com.moxi.goods.entity.CardProject.class));
    }

    @Test
    void cardUpdateOnMissingCardIsNotFound() {
        when(cardMapper.selectById(5L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.cardUpdate(5L, Map.of("name", "新名字")));
        assertEquals(ErrorCode.NOT_FOUND.getCode(), ex.getCode());
        verify(cardMapper, never()).update(any(), any());
    }

    @Test
    void cardUpdateReplacesScopeOnlyWhenProvided() {
        Card c = new Card();
        c.setId(5L);
        c.setName("旧名字");
        c.setCardType("STORED");
        c.setDeleted(0);
        when(cardMapper.selectById(5L)).thenReturn(c);
        when(projectMapper.selectById(7L)).thenReturn(project(7L));

        controller.cardUpdate(5L, Map.of(
                "name", "新名字",
                "projects", List.of(Map.of("projectId", 7, "times", 3))));

        verify(cardMapper).update(isNull(), any());
        verify(cardProjectMapper).delete(any());
        verify(cardProjectMapper).insert(argThat((com.moxi.goods.entity.CardProject cp) ->
                cp.getCardId().equals(5L) && cp.getProjectId().equals(7L)
                        && cp.getTimes().equals(3)));
    }

    @Test
    void cardUpdateWithoutProjectsKeepsScope() {
        Card c = new Card();
        c.setId(5L);
        c.setName("旧名字");
        c.setCardType("STORED");
        c.setDeleted(0);
        when(cardMapper.selectById(5L)).thenReturn(c);

        controller.cardUpdate(5L, Map.of("price", "100"));

        verify(cardMapper).update(isNull(), any());
        verifyNoInteractions(cardProjectMapper);
    }

    /** lastSql 没有公开 getter，只能读字段。 */
    private static String lastSql(Wrapper<?> q) {
        try {
            var f = com.baomidou.mybatisplus.core.conditions.AbstractWrapper.class
                    .getDeclaredField("lastSql");
            f.setAccessible(true);
            var shared = (com.baomidou.mybatisplus.core.conditions.SharedString) f.get(q);
            String v = shared.getStringValue();
            return v == null ? "" : v;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
