package com.moxi.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.system.config.UploadProperties;
import com.moxi.system.entity.SysStore;
import com.moxi.system.mapper.SysStoreMapper;
import com.moxi.system.service.SysStoreService;
import com.moxi.system.support.ImageFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 门店资料：门店查询与静态收款码图片维护。
 */
@Service
public class SysStoreServiceImpl extends ServiceImpl<SysStoreMapper, SysStore>
        implements SysStoreService {

    private static final Logger log = LoggerFactory.getLogger(SysStoreServiceImpl.class);

    /** 收款码单独一个目录，和头像分开放，备份和清理都好找。 */
    private static final String SUB_DIR = "store-qr";

    private final UploadProperties uploadProperties;

    public SysStoreServiceImpl(UploadProperties uploadProperties) {
        this.uploadProperties = uploadProperties;
    }

    @Override
    public SysStore findById(Long storeId) {
        if (storeId == null) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<SysStore>()
                .eq(SysStore::getId, storeId)
                .eq(SysStore::getDeleted, 0));
    }

    @Override
    public SysStore savePayQr(Long storeId, MultipartFile file) {
        SysStore store = require(storeId);
        String relative = ImageFiles.store(uploadProperties, SUB_DIR, "pay-qr-" + storeId,
                file, "请选择收款码图片");

        String old = store.getPayQrPath();
        store.setPayQrPath(relative);
        // 用 UpdateWrapper 显式 set 而不是 updateById：updateById 默认跳过 null 字段，
        // 而这里的语义就是「把这一列写成某个值」，显式一点不留歧义
        this.update(new UpdateWrapper<SysStore>()
                .eq("id", storeId)
                .set("pay_qr_path", store.getPayQrPath()));
        // 同一毫秒内连传两次会生成同名文件，此时 old 就是刚写进去的那个；
        // 照着删会把新图删掉，页面读出来是「上传成功但图片不存在」
        if (!store.getPayQrPath().equals(old)) {
            ImageFiles.deleteQuietly(uploadProperties, old);
        }
        log.info("门店收款码保存成功 storeId={} path={}", storeId, relative);
        return store;
    }

    @Override
    public SysStore clearPayQr(Long storeId) {
        SysStore store = require(storeId);
        String old = store.getPayQrPath();
        store.setPayQrPath(null);
        // 置空必须显式 set，否则 updateById 会把这列原样留在库里
        this.update(new UpdateWrapper<SysStore>()
                .eq("id", storeId)
                .set("pay_qr_path", null));
        ImageFiles.deleteQuietly(uploadProperties, old);
        log.info("门店收款码已清除 storeId={}", storeId);
        return store;
    }

    @Override
    public PayQrImage readPayQr(Long storeId) {
        SysStore store = findById(storeId);
        if (store == null) {
            return null;
        }
        ImageFiles.Image image = ImageFiles.read(uploadProperties, store.getPayQrPath());
        return image == null ? null : new PayQrImage(image.bytes(), image.contentType());
    }

    private SysStore require(Long storeId) {
        SysStore store = findById(storeId);
        if (store == null) {
            log.warn("门店不存在 storeId={}", storeId);
            throw new BusinessException(ErrorCode.NOT_FOUND, "门店不存在");
        }
        return store;
    }
}
