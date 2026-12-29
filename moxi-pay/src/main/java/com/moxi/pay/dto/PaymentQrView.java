package com.moxi.pay.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 扫码支付的展示信息：前端把 qrCode 渲染成二维码给顾客扫。 */
@Data
public class PaymentQrView {
    private String payNo;
    private Long orderId;
    private String payType;
    private BigDecimal amount;
    /** 二维码内容（支付宝返回的 qr_code 链接）。 */
    private String qrCode;
    /**
     * 手机网站收银台链接：iOS 等扫不了码的设备直接打开它，用支付宝账号 + 密码付款。
     * 与 qrCode 指向同一个支付单，顾客任选其一。
     */
    private String payUrl;
    /** 二维码有效期，秒。 */
    private int expireSeconds;
}
