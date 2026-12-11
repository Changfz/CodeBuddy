package com.moxi.admin.controller;

import com.moxi.common.Result;
import com.moxi.system.entity.SysStore;
import com.moxi.system.service.SysStoreService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 门店资料维护。目前只管一件事：柜台那张静态收款码图片。
 *
 * <p>它和支付宝二维码的区别：这张是贴在柜台上不动的，没有回调、没有有效期，
 * 收银员看着顾客扫完、确认到账后手工点收款（收银台 payType=QRCODE）。
 * 所以这里只负责「把这张图存下来、让收银台能调出来给顾客看」。
 */
@RestController
@RequestMapping("/admin/stores")
public class StoreController {

    private final SysStoreService storeService;

    public StoreController(SysStoreService storeService) {
        this.storeService = storeService;
    }

    @GetMapping("/{id}")
    public Result<Map<String, Object>> get(@PathVariable Long id) {
        return Result.ok(view(storeService.findById(id)));
    }

    @PostMapping("/{id}/pay-qr")
    public Result<Map<String, Object>> uploadPayQr(@PathVariable Long id,
                                                   @RequestParam("file") MultipartFile file) {
        return Result.ok(view(storeService.savePayQr(id, file)));
    }

    @DeleteMapping("/{id}/pay-qr")
    public Result<Map<String, Object>> clearPayQr(@PathVariable Long id) {
        return Result.ok(view(storeService.clearPayQr(id)));
    }

    /**
     * 收款码图片本身。
     *
     * <p>不做成静态资源直接暴露：门店码等同于收款凭证，挂在公开路径上等于把
     * 「扫码付给这家店」的入口送给任何拿到链接的人。收银台带 JWT 取，页面里
     * 用 blob 显示。
     */
    @GetMapping("/{id}/pay-qr/image")
    public ResponseEntity<byte[]> payQrImage(@PathVariable Long id) {
        SysStoreService.PayQrImage image = storeService.readPayQr(id);
        if (image == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                // 类型跟着实际文件走：允许传 JPG/WEBP，写死 PNG 会让浏览器解码失败
                .contentType(MediaType.parseMediaType(image.contentType()))
                // 图片换了 URL 会变（文件名带时间戳），缓存一分钟足够，不用 no-store
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)))
                .body(image.bytes());
    }

    /** 门店不存在时不能返回 200 空壳，页面会误以为「没配图」而不是「门店没了」。 */
    private Map<String, Object> view(SysStore store) {
        if (store == null) {
            throw new com.moxi.common.BusinessException(
                    com.moxi.common.ErrorCode.NOT_FOUND, "门店不存在");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", store.getId());
        m.put("name", store.getName());
        boolean hasQr = store.getPayQrPath() != null && !store.getPayQrPath().isBlank();
        m.put("hasPayQr", hasQr);
        // 带上版本号，前端可以据此判断图片是否换过，避免一直显示旧图
        m.put("payQrVersion", hasQr ? store.getPayQrPath() : null);
        return m;
    }
}
