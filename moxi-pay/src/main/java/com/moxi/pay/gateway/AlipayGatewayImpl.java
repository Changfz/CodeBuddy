package com.moxi.pay.gateway;

import com.alipay.api.AlipayApiException;
import com.alipay.api.AlipayClient;
import com.alipay.api.DefaultAlipayClient;
import com.alipay.api.domain.AlipayTradePrecreateModel;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.domain.AlipayTradeWapPayModel;
import com.alipay.api.internal.util.AlipaySignature;
import com.alipay.api.request.AlipayTradePrecreateRequest;
import com.alipay.api.request.AlipayTradeQueryRequest;
import com.alipay.api.request.AlipayTradeWapPayRequest;
import com.alipay.api.response.AlipayTradePrecreateResponse;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.alipay.api.response.AlipayTradeWapPayResponse;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.pay.config.AlipayProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/** 支付宝当面付真实实现（沙箱与正式只差网关地址）。 */
@Component
public class AlipayGatewayImpl implements AlipayGateway {

    private static final Logger log = LoggerFactory.getLogger(AlipayGatewayImpl.class);
    private static final String CHARSET = "UTF-8";
    private static final String FORMAT = "json";

    private final AlipayProperties properties;
    private final AlipayClient client;

    public AlipayGatewayImpl(AlipayProperties properties) {
        this.properties = properties;
        if (properties.usable()) {
            this.client = new DefaultAlipayClient(properties.getGatewayUrl(), properties.getAppId(),
                    properties.getPrivateKey(), FORMAT, CHARSET, properties.getAlipayPublicKey(),
                    properties.getSignType());
        } else {
            // 未配置时不构造客户端，调用 usable() 的地方会先拦住
            log.warn("支付宝支付未配置，扫码支付与收银台链接不可用");
            this.client = null;
        }
    }

    /** 支付宝配置齐全且客户端已初始化。 */
    @Override
    public boolean usable() {
        return client != null;
    }

    /** 当面付预下单，返回二维码内容。 */
    @Override
    public String precreate(String payNo, BigDecimal amount, String subject) {
        requireUsable();

        AlipayTradePrecreateModel model = new AlipayTradePrecreateModel();
        model.setOutTradeNo(payNo);
        model.setTotalAmount(amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        model.setSubject(subject == null || subject.isBlank() ? "莫西美业消费" : subject);
        // 二维码 5 分钟有效，与前端提示一致；超时后支付单仍是待支付，可重新下单
        model.setTimeoutExpress("5m");

        AlipayTradePrecreateRequest request = new AlipayTradePrecreateRequest();
        request.setBizModel(model);
        if (properties.getNotifyUrl() != null && !properties.getNotifyUrl().isBlank()) {
            request.setNotifyUrl(properties.getNotifyUrl());
        }

        try {
            AlipayTradePrecreateResponse response = client.execute(request);
            if (!response.isSuccess()) {
                log.warn("支付宝预下单失败 payNo={} code={} msg={} subMsg={}", payNo,
                        response.getCode(), response.getMsg(), response.getSubMsg());
                throw new BusinessException(ErrorCode.INTERNAL,
                        "支付宝下单失败：" + nullToEmpty(response.getSubMsg(), response.getMsg()));
            }
            log.info("支付宝预下单成功 payNo={} amount={}", payNo, amount);
            return response.getQrCode();
        } catch (AlipayApiException e) {
            log.error("支付宝预下单异常 payNo={}", payNo, e);
            throw new BusinessException(ErrorCode.INTERNAL, "支付宝下单异常：" + e.getMessage());
        }
    }

    /** 生成手机网站支付链接。 */
    @Override
    public String pagePayUrl(String payNo, BigDecimal amount, String subject, String returnUrl) {
        requireUsable();

        AlipayTradeWapPayModel model = new AlipayTradeWapPayModel();
        model.setOutTradeNo(payNo);
        model.setTotalAmount(amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        model.setSubject(subject == null || subject.isBlank() ? "莫西美业消费" : subject);
        // QUICK_WAP_WAY 是手机网站支付的固定产品码，填错会被支付宝直接拒绝
        model.setProductCode("QUICK_WAP_WAY");
        // 与二维码共用同一个 out_trade_no，两边谁先付都算这一单
        model.setTimeoutExpress("5m");

        AlipayTradeWapPayRequest request = new AlipayTradeWapPayRequest();
        request.setBizModel(model);
        if (returnUrl != null && !returnUrl.isBlank()) {
            request.setReturnUrl(returnUrl);
        }
        if (properties.getNotifyUrl() != null && !properties.getNotifyUrl().isBlank()) {
            request.setNotifyUrl(properties.getNotifyUrl());
        }

        try {
            // pageExecute 不发请求，只按参数拼好带签名的 URL；GET 版才能直接被浏览器打开
            AlipayTradeWapPayResponse response = client.pageExecute(request, "GET");
            String url = response == null ? null : response.getBody();
            if (url == null || url.isBlank()) {
                log.warn("支付宝收银台链接生成失败 payNo={} body={}", payNo,
                        response == null ? "null" : response.getBody());
                throw new BusinessException(ErrorCode.INTERNAL, "支付宝收银台链接生成失败");
            }
            return url;
        } catch (AlipayApiException e) {
            log.error("支付宝收银台链接生成异常 payNo={}", payNo, e);
            throw new BusinessException(ErrorCode.INTERNAL, "支付宝收银台链接生成异常：" + e.getMessage());
        }
    }

    /** 验签并解析异步通知；验签失败返回 null。 */
    @Override
    public AlipayNotify parseNotify(Map<String, String> params) {
        if (!properties.usable()) {
            return null;
        }
        try {
            // rsaCheckV1 会就地剔除 sign / sign_type 再按字典序拼接验签，
            // 因此先拷一份，别把调用方（Controller 的原始参数）改坏
            Map<String, String> signed = new HashMap<>(params);
            boolean passed = AlipaySignature.rsaCheckV1(signed, properties.getAlipayPublicKey(),
                    CHARSET, properties.getSignType());
            if (!passed) {
                log.warn("支付宝回调验签失败 outTradeNo={}", params.get("out_trade_no"));
                return null;
            }
        } catch (AlipayApiException e) {
            log.error("支付宝回调验签异常", e);
            return null;
        }

        String tradeStatus = params.get("trade_status");
        boolean success = "TRADE_SUCCESS".equals(tradeStatus) || "TRADE_FINISHED".equals(tradeStatus);
        BigDecimal amount = null;
        String totalAmount = params.get("total_amount");
        if (totalAmount != null && !totalAmount.isBlank()) {
            amount = new BigDecimal(totalAmount);
        }
        return new AlipayNotify(params.get("out_trade_no"), params.get("trade_no"), amount, success);
    }

    /** 查询支付宝侧交易状态；交易不存在时返回 null。 */
    @Override
    public String queryTradeStatus(String payNo) {
        requireUsable();

        AlipayTradeQueryModel model = new AlipayTradeQueryModel();
        model.setOutTradeNo(payNo);
        AlipayTradeQueryRequest request = new AlipayTradeQueryRequest();
        request.setBizModel(model);

        try {
            AlipayTradeQueryResponse response = client.execute(request);
            if (!response.isSuccess()) {
                // ACQ.TRADE_NOT_EXIST 表示顾客还没扫码，属于正常情况
                log.info("支付宝查单未成功 payNo={} code={} subMsg={}", payNo,
                        response.getCode(), response.getSubMsg());
                return null;
            }
            return response.getTradeStatus();
        } catch (AlipayApiException e) {
            log.error("支付宝查单异常 payNo={}", payNo, e);
            return null;
        }
    }

    private void requireUsable() {
        if (!usable()) {
            throw new BusinessException(ErrorCode.INTERNAL,
                    "支付宝支付未配置，请设置 MOXI_ALIPAY_APP_ID / 私钥 / 支付宝公钥");
        }
    }

    private static String nullToEmpty(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second == null ? "" : second;
    }
}
