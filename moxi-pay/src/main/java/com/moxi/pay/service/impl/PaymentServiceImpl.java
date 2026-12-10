package com.moxi.pay.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.moxi.common.BusinessException;
import com.moxi.common.ErrorCode;
import com.moxi.order.entity.Order;
import com.moxi.order.service.OrderService;
import com.moxi.pay.dto.PaymentQrView;
import com.moxi.pay.entity.CallbackLog;
import com.moxi.pay.entity.Payment;
import com.moxi.pay.enums.PaymentStatus;
import com.moxi.pay.gateway.AlipayGateway;
import com.moxi.pay.mapper.CallbackLogMapper;
import com.moxi.pay.mapper.PaymentMapper;
import com.moxi.pay.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class PaymentServiceImpl extends ServiceImpl<PaymentMapper, Payment>
        implements PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentServiceImpl.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final OrderService orderService;
    private final CallbackLogMapper callbackLogMapper;
    private final AlipayGateway alipayGateway;

    public PaymentServiceImpl(OrderService orderService, CallbackLogMapper callbackLogMapper,
                              AlipayGateway alipayGateway) {
        this.orderService = orderService;
        this.callbackLogMapper = callbackLogMapper;
        this.alipayGateway = alipayGateway;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Payment createPayment(Long orderId, String payType, BigDecimal amount) {
        Order order = orderService.findById(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "订单不存在，id=" + orderId);
        }
        if (order.getStatus() == null || order.getStatus() != 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "订单不是待支付状态，无法发起支付");
        }

        // 复用未完成的支付单，避免用户重复点支付产生多条待支付记录
        Payment existing = this.getOne(new LambdaQueryWrapper<Payment>()
                .eq(Payment::getOrderId, orderId)
                .eq(Payment::getStatus, PaymentStatus.PENDING.getCode())
                .orderByDesc(Payment::getId)
                .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }

        BigDecimal payAmount = amount == null ? order.getPayAmount() : amount;
        if (payAmount == null || payAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "支付金额必须大于 0");
        }

        Payment payment = new Payment();
        payment.setPayNo(generatePayNo());
        payment.setOrderId(order.getId());
        payment.setOrderNo(order.getOrderNo());
        payment.setStoreId(order.getStoreId());
        payment.setMemberId(order.getMemberId());
        payment.setPayType(payType);
        payment.setAmount(payAmount);
        payment.setStatus(PaymentStatus.PENDING.getCode());
        this.save(payment);
        return payment;
    }

    @Override
    public Payment findByNo(String payNo) {
        return this.getOne(new LambdaQueryWrapper<Payment>().eq(Payment::getPayNo, payNo));
    }

    @Override
    // 故意不加 @Transactional：precreate 是一次外部 HTTP 调用，不该占着数据库连接等网络；
    // 而且下单失败时保留 PENDING 支付单正好让顾客重扫时复用，比回滚掉更合理。
    public PaymentQrView createQrPayment(Long orderId, String payType, BigDecimal amount) {
        if (!"ALIPAY".equals(payType)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    "扫码支付目前只支持支付宝，payType=" + payType);
        }
        if (!alipayGateway.usable()) {
            throw new BusinessException(ErrorCode.INTERNAL,
                    "支付宝支付未配置，请设置 MOXI_ALIPAY_APP_ID / 私钥 / 支付宝公钥");
        }

        Payment payment = createPayment(orderId, payType, amount);

        PaymentQrView view = new PaymentQrView();
        view.setPayNo(payment.getPayNo());
        view.setOrderId(payment.getOrderId());
        view.setPayType(payment.getPayType());
        view.setAmount(payment.getAmount());
        view.setExpireSeconds(300);

        // 已成功的支付单不再重复下单，直接把状态回给前端
        if (payment.getStatus() != null && payment.getStatus() == PaymentStatus.SUCCESS.getCode()) {
            view.setQrCode(null);
            view.setPayUrl(null);
            return view;
        }

        String subject = "订单 " + payment.getOrderNo();
        String qrCode = alipayGateway.precreate(payment.getPayNo(), payment.getAmount(), subject);
        view.setQrCode(qrCode);

        // 收银台链接生成失败不该拖垮扫码：二维码仍是主路径，链接只是 iOS 的备用入口
        try {
            view.setPayUrl(alipayGateway.pagePayUrl(payment.getPayNo(), payment.getAmount(), subject, null));
        } catch (RuntimeException e) {
            log.warn("生成支付宝收银台链接失败，仅返回二维码 payNo={}", payment.getPayNo(), e);
        }
        return view;
    }

    @Override
    public String checkoutUrl(String payNo, String returnUrl) {
        Payment payment = findByNo(payNo);
        if (payment == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "支付单不存在，payNo=" + payNo);
        }
        if (payment.getStatus() != null && payment.getStatus() == PaymentStatus.SUCCESS.getCode()) {
            return null;
        }
        if (!alipayGateway.usable()) {
            throw new BusinessException(ErrorCode.INTERNAL,
                    "支付宝支付未配置，请设置 MOXI_ALIPAY_APP_ID / 私钥 / 支付宝公钥");
        }
        return alipayGateway.pagePayUrl(payment.getPayNo(), payment.getAmount(),
                "订单 " + payment.getOrderNo(), returnUrl);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String handleAlipayNotify(Map<String, String> params) {
        AlipayGateway.AlipayNotify notify = alipayGateway.parseNotify(params);
        if (notify == null) {
            // 验签失败：不回 success，让支付宝重试；同时记日志便于排查配置错误
            log.warn("支付宝回调验签失败，原始参数 outTradeNo={}", params.get("out_trade_no"));
            return "failure";
        }
        if (!notify.success()) {
            // 非成功状态（如 WAIT_BUYER_PAY）不需要推进订单，但要应答 success 停止重试
            log.info("支付宝回调非成功状态 payNo={} status={}", notify.payNo(), params.get("trade_status"));
            return "success";
        }

        Payment payment = findByNo(notify.payNo());
        if (payment == null) {
            log.warn("支付宝回调找不到支付单 payNo={}", notify.payNo());
            return "failure";
        }
        // 金额核对：防止用 1 分钱的通知去推进一张大额订单
        if (notify.amount() != null && notify.amount().compareTo(payment.getAmount()) != 0) {
            log.error("支付宝回调金额不符 payNo={} 通知={} 本地={}", notify.payNo(),
                    notify.amount(), payment.getAmount());
            return "failure";
        }

        handleCallback("ALIPAY", notify.payNo(), notify.tradeNo(), params.toString());
        return "success";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean syncFromAlipay(String payNo) {
        Payment payment = findByNo(payNo);
        if (payment == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "支付单不存在，payNo=" + payNo);
        }
        if (payment.getStatus() != null && payment.getStatus() == PaymentStatus.SUCCESS.getCode()) {
            // 支付单已成功但订单可能还没推进（例如上次回调里订单侧异常），
            // 这里补一次；markPaid 自身幂等，订单已支付时返回 false。
            boolean advanced = orderService.markPaid(payment.getOrderId(), payment.getAmount(),
                    payment.getPayType());
            if (advanced) {
                log.warn("支付单已成功但订单未推进，已补偿 payNo={} orderId={}", payNo,
                        payment.getOrderId());
            }
            return advanced;
        }
        String status = alipayGateway.queryTradeStatus(payNo);
        if (!"TRADE_SUCCESS".equals(status) && !"TRADE_FINISHED".equals(status)) {
            return false;
        }
        // 查单没有 trade_no 时用支付单号兜底，保证幂等键稳定
        return handleCallback("ALIPAY", payNo, "QUERY-" + payNo, "queried status=" + status);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean handleCallback(String payType, String payNo, String transactionId, String rawBody) {
        if (payNo == null || transactionId == null) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "回调缺少 payNo 或 transactionId");
        }

        CallbackLog callbackLog = new CallbackLog();
        callbackLog.setPayType(payType);
        callbackLog.setTransactionId(transactionId);
        callbackLog.setPayNo(payNo);
        callbackLog.setRawBody(rawBody);
        callbackLog.setProcessStatus(0);
        try {
            callbackLogMapper.insert(callbackLog);
        } catch (DuplicateKeyException e) {
            // 唯一索引挡住重复回调，直接返回，不再重复推进订单
            log.info("重复支付回调已忽略 payType={} transactionId={}", payType, transactionId);
            return false;
        }

        Payment payment = findByNo(payNo);
        if (payment == null) {
            markCallbackFailed(callbackLog.getId(), "支付单不存在 payNo=" + payNo);
            throw new BusinessException(ErrorCode.NOT_FOUND, "支付单不存在，payNo=" + payNo);
        }

        int affected = getBaseMapper().markSuccess(payment.getId(), transactionId, LocalDateTime.now());
        if (affected == 0) {
            // 支付单已被其他回调处理（并发或重复），视为幂等命中
            markCallbackProcessed(callbackLog.getId());
            log.info("支付单已处理，跳过 payNo={} status={}", payNo, payment.getStatus());
            return false;
        }

        // 推进订单状态；订单已支付时 markPaid 返回 false，不视为错误
        orderService.markPaid(payment.getOrderId(), payment.getAmount(), payment.getPayType());
        markCallbackProcessed(callbackLog.getId());
        return true;
    }

    private void markCallbackProcessed(Long id) {
        CallbackLog update = new CallbackLog();
        update.setId(id);
        update.setProcessStatus(1);
        callbackLogMapper.updateById(update);
    }

    private void markCallbackFailed(Long id, String errorMsg) {
        CallbackLog update = new CallbackLog();
        update.setId(id);
        update.setProcessStatus(2);
        update.setErrorMsg(errorMsg.length() > 500 ? errorMsg.substring(0, 500) : errorMsg);
        callbackLogMapper.updateById(update);
    }

    private String generatePayNo() {
        return "MP" + LocalDateTime.now().format(NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }
}
