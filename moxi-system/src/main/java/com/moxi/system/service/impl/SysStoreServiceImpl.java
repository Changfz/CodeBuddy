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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

@Service
public class SysStoreServiceImpl extends ServiceImpl<SysStoreMapper, SysStore>
        implements SysStoreService {

    private static final Logger log = LoggerFactory.getLogger(SysStoreServiceImpl.class);

    /** 收款码是给顾客扫的，PNG/JPEG 足够；不接 SVG——SVG 能带脚本，等于给自己开个 XSS 口子。 */
    private static final String ALLOWED_EXT = "png,jpg,jpeg,webp";
    private static final long MAX_BYTES = 4L * 1024 * 1024;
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
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择收款码图片");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "图片不能超过 4MB");
        }
        String ext = extensionOf(file.getOriginalFilename());
        if (ext == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "只支持 PNG、JPG、WEBP 图片");
        }

        // 文件名自己生成：原始文件名可能带中文、空格、../，一律不用
        String fileName = "pay-qr-" + storeId + "-" + System.currentTimeMillis() + "." + ext;
        Path target = root().resolve(SUB_DIR).resolve(fileName);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("保存收款码图片失败 dir={}", target.getParent(), e);
            throw new BusinessException(ErrorCode.INTERNAL, "图片保存失败，请重试");
        }

        String old = store.getPayQrPath();
        store.setPayQrPath(SUB_DIR + "/" + fileName);
        // 用 UpdateWrapper 显式 set 而不是 updateById：updateById 默认跳过 null 字段，
        // 而这里的语义就是「把这一列写成某个值」，显式一点不留歧义
        this.update(new UpdateWrapper<SysStore>()
                .eq("id", storeId)
                .set("pay_qr_path", store.getPayQrPath()));
        // 同一毫秒内连传两次会生成同名文件，此时 old 就是刚写进去的那个；
        // 照着删会把新图删掉，页面读出来是「上传成功但图片不存在」
        if (!store.getPayQrPath().equals(old)) {
            deleteQuietly(old);
        }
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
        deleteQuietly(old);
        return store;
    }

    @Override
    public PayQrImage readPayQr(Long storeId) {
        SysStore store = findById(storeId);
        if (store == null || store.getPayQrPath() == null || store.getPayQrPath().isBlank()) {
            return null;
        }
        Path file = root().resolve(store.getPayQrPath()).normalize();
        // 库里存的路径理论上都来自本服务，但读之前仍然要确认没跑出根目录
        if (!file.startsWith(root())) {
            log.warn("收款码路径越界，已忽略 path={}", store.getPayQrPath());
            return null;
        }
        if (!Files.isReadable(file)) {
            log.warn("收款码图片不存在 path={}", file);
            return null;
        }
        try {
            return new PayQrImage(Files.readAllBytes(file), mediaTypeOf(store.getPayQrPath()));
        } catch (IOException e) {
            log.error("读取收款码图片失败 path={}", file, e);
            return null;
        }
    }

    /** 按扩展名给媒体类型。库里存的路径都是本服务生成的，扩展名可信。 */
    private static String mediaTypeOf(String relative) {
        String ext = extensionOf(relative);
        if (ext == null) {
            return "image/png";
        }
        return switch (ext) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "webp" -> "image/webp";
            default -> "image/png";
        };
    }

    private SysStore require(Long storeId) {
        SysStore store = findById(storeId);
        if (store == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "门店不存在");
        }
        return store;
    }

    private Path root() {
        return Paths.get(uploadProperties.getDir()).toAbsolutePath().normalize();
    }

    private static String extensionOf(String name) {
        if (name == null) {
            return null;
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return null;
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ALLOWED_EXT.contains(ext) ? ext : null;
    }

    /** 删旧图失败不该让整个上传失败，记日志就够。 */
    private void deleteQuietly(String relative) {
        if (relative == null || relative.isBlank()) {
            return;
        }
        Path file = root().resolve(relative).normalize();
        if (!file.startsWith(root())) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("删除旧收款码失败 path={}", file, e);
        }
    }
}
