package com.moxi.pay.support;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/**
 * 把一段文本画成 PNG 二维码。
 *
 * <p>收银员在后台点「手机付款」时，顾客就坐在对面等，
 * 所以码必须由服务端直接出图，不能再要求前台去外部工具生成。
 */
public final class QrCodePng {

    private QrCodePng() {
    }

    /**
     * @param content 二维码内容，通常是收银台链接
     * @param size    边长像素，建议 ≥ 300 才能被手机稳定识别
     */
    public static byte[] of(String content, int size) {
        if (content == null || content.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "二维码内容不能为空");
        }
        int side = Math.max(120, Math.min(size, 1200));

        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        // 中等纠错：留出约 15% 冗余，顾客隔着柜台斜着扫也能认出来
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        // 白边留够，否则部分扫码器会因为贴近边界而识别失败
        hints.put(EncodeHintType.MARGIN, 2);

        try {
            BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, side, side, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL, "二维码生成失败：" + e.getMessage());
        }
    }
}
