package com.moxi.app.controller;

import com.moxi.goods.entity.GoodsSpu;
import com.moxi.goods.mapper.GoodsSpuMapper;
import com.moxi.system.config.UploadProperties;
import com.moxi.system.support.ImageFiles;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Objects;

/**
 * 小程序商城商品主图。
 *
 * <p>商品列表与详情返回的是库里存的相对路径，小程序不能直接当 URL 用；
 * 这里按 SPU id 出图，不暴露任意文件路径（避免拿上传目录当文件服务器翻）。
 * 只出在架商品的图，下架商品一律 404。
 */
@RestController
@RequestMapping("/app/catalog/goods")
public class AppCatalogImageController {

    private final GoodsSpuMapper spuMapper;
    private final UploadProperties uploadProperties;

    public AppCatalogImageController(GoodsSpuMapper spuMapper,
                                     UploadProperties uploadProperties) {
        this.spuMapper = spuMapper;
        this.uploadProperties = uploadProperties;
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable Long id) {
        GoodsSpu spu = spuMapper.selectById(id);
        if (spu == null
                || !Objects.equals(spu.getStatus(), 1)
                || !Objects.equals(spu.getDeleted(), 0)) {
            return ResponseEntity.notFound().build();
        }
        ImageFiles.Image image = ImageFiles.read(uploadProperties, spu.getMainImage());
        if (image == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                // 主图文件名带时间戳，换图 URL 会变；缓存十分钟减少重复拉图
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)))
                .body(image.bytes());
    }
}
