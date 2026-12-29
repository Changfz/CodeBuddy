package com.moxi.app.controller;

import com.moxi.goods.entity.GoodsSpu;
import com.moxi.goods.mapper.GoodsSpuMapper;
import com.moxi.system.config.UploadProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 小程序商品主图公开接口。 */
class AppCatalogImageControllerTest {

    private final GoodsSpuMapper spuMapper = mock(GoodsSpuMapper.class);

    private GoodsSpu spu(Long id, Integer status, Integer deleted, String mainImage) {
        GoodsSpu s = new GoodsSpu();
        s.setId(id);
        s.setStatus(status);
        s.setDeleted(deleted);
        s.setMainImage(mainImage);
        return s;
    }

    @Test
    void onSaleGoodsReturnsImageBytes(@TempDir Path dir) throws Exception {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        Path goods = Files.createDirectories(dir.resolve("goods"));
        Files.write(goods.resolve("spu-1.png"), "png-bytes".getBytes(StandardCharsets.UTF_8));
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, 1, 0, "goods/spu-1.png"));

        var res = new AppCatalogImageController(spuMapper, props).image(1L);

        assertEquals(200, res.getStatusCode().value());
        assertEquals("image/png", res.getHeaders().getContentType().toString());
        assertArrayEquals("png-bytes".getBytes(StandardCharsets.UTF_8), res.getBody());
    }

    @Test
    void offlineGoodsIs404(@TempDir Path dir) {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, 0, 0, "goods/spu-1.png"));

        assertEquals(404, new AppCatalogImageController(spuMapper, props).image(1L)
                .getStatusCode().value());
    }

    @Test
    void deletedGoodsIs404(@TempDir Path dir) {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, 1, 1, "goods/spu-1.png"));

        assertEquals(404, new AppCatalogImageController(spuMapper, props).image(1L)
                .getStatusCode().value());
    }

    @Test
    void missingGoodsIs404(@TempDir Path dir) {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        when(spuMapper.selectById(1L)).thenReturn(null);

        assertEquals(404, new AppCatalogImageController(spuMapper, props).image(1L)
                .getStatusCode().value());
    }

    @Test
    void goodsWithoutMainImageIs404(@TempDir Path dir) {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, 1, 0, null));

        assertEquals(404, new AppCatalogImageController(spuMapper, props).image(1L)
                .getStatusCode().value());
    }

    @Test
    void pathOutsideUploadRootIs404(@TempDir Path dir) {
        UploadProperties props = new UploadProperties();
        props.setDir(dir.toString());
        when(spuMapper.selectById(1L)).thenReturn(spu(1L, 1, 0, "../../etc/passwd"));

        assertEquals(404, new AppCatalogImageController(spuMapper, props).image(1L)
                .getStatusCode().value());
    }
}
