package com.moxi.system.service;

import com.moxi.system.entity.SysStore;
import org.springframework.web.multipart.MultipartFile;

/**
 * 门店资料。目前只有「门店名」和「静态收款码图片」两件事要维护。
 */
public interface SysStoreService {

    /** 取门店，不存在返回 null。 */
    SysStore findById(Long storeId);

    /**
     * 上传/替换门店静态收款码图片。
     *
     * <p>替换时旧图会被删掉——同一家店只会贴一张码，留着旧文件只会在
     * 备份里堆垃圾，还会让人分不清哪张才是现在用的。
     *
     * @return 更新后的门店
     */
    SysStore savePayQr(Long storeId, MultipartFile file);

    /** 删除收款码图片，收银台的「门店码」按钮随之提示未配置。 */
    SysStore clearPayQr(Long storeId);

    /**
     * 读收款码图片的原始字节。
     *
     * <p>一起带回 Content-Type：允许传 JPG/WEBP，全按 image/png 发出去
     * 会让浏览器按错的格式解码（Safari 直接显示破图）。
     *
     * @return 图片内容；没配置或文件已丢失返回 null
     */
    PayQrImage readPayQr(Long storeId);

    /** 收款码图片内容与它真实的媒体类型。 */
    record PayQrImage(byte[] bytes, String contentType) {
    }
}
