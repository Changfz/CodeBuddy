package com.moxi.system.support;

import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.system.config.UploadProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * 上传图片的落盘与读取。
 *
 * <p>门店收款码和员工头像是同一件事：校验格式大小、换个安全文件名、存相对路径、
 * 替换时删旧图。写两遍迟早有一遍忘了校验，所以抽在这里。
 *
 * <p>只接位图，不接 SVG——SVG 能带脚本，等于给自己开个 XSS 口子。
 */
public final class ImageFiles {

    private static final Logger log = LoggerFactory.getLogger(ImageFiles.class);

    private static final String ALLOWED_EXT = "png,jpg,jpeg,webp";
    private static final long MAX_BYTES = 4L * 1024 * 1024;

    private ImageFiles() {
    }

    /** 上传后的图片：字节内容与它真实的媒体类型。 */
    public record Image(byte[] bytes, String contentType) {
    }

    /**
     * 把上传文件写进 {@code <upload.dir>/<subDir>/}，返回相对路径（含子目录）。
     *
     * <p>文件名自己生成：原始文件名可能带中文、空格、../，一律不用。
     *
     * @param prefix 文件名前缀，如 {@code avatar-3-1712.png} 里的 {@code avatar-3}
     */
    public static String store(UploadProperties props, String subDir, String prefix,
                               MultipartFile file, String emptyHint) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, emptyHint);
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "图片不能超过 4MB");
        }
        String ext = extensionOf(file.getOriginalFilename());
        if (ext == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "只支持 PNG、JPG、WEBP 图片");
        }

        String fileName = prefix + "-" + System.currentTimeMillis() + "." + ext;
        Path root = root(props);
        Path target = root.resolve(subDir).resolve(fileName);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("保存图片失败 dir={}", target.getParent(), e);
            throw new BusinessException(ErrorCode.INTERNAL, "图片保存失败，请重试");
        }
        return subDir + "/" + fileName;
    }

    /** 读相对路径指向的图片；没配置、越界或文件已丢失都返回 null。 */
    public static Image read(UploadProperties props, String relative) {
        if (relative == null || relative.isBlank()) {
            return null;
        }
        Path root = root(props);
        Path file = root.resolve(relative).normalize();
        // 库里存的路径理论上都来自本服务，但读之前仍然要确认没跑出根目录
        if (!file.startsWith(root)) {
            log.warn("图片路径越界，已忽略 path={}", relative);
            return null;
        }
        if (!Files.isReadable(file)) {
            log.warn("图片不存在 path={}", file);
            return null;
        }
        try {
            return new Image(Files.readAllBytes(file), mediaTypeOf(relative));
        } catch (IOException e) {
            log.error("读取图片失败 path={}", file, e);
            return null;
        }
    }

    /** 删旧图失败不该让整个上传失败，记日志就够。 */
    public static void deleteQuietly(UploadProperties props, String relative) {
        if (relative == null || relative.isBlank()) {
            return;
        }
        Path root = root(props);
        Path file = root.resolve(relative).normalize();
        if (!file.startsWith(root)) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("删除旧图片失败 path={}", file, e);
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

    private static Path root(UploadProperties props) {
        return Paths.get(props.getDir()).toAbsolutePath().normalize();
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
}
