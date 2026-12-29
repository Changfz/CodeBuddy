package com.moxi.message.sender;

/**
 * 这条消息在这个通道上送不到，但换通道还能试。
 *
 * <p>典型场景：提醒要走微信，可顾客还没在小程序登录过、库里只有柜台建档时的
 * {@code staff:手机号} 占位 openid。这不算「发送失败」——消息本身没毛病，
 * 只是这个人这个通道联系不上。调度器收到这个异常会改发站内信，
 * 让顾客下次打开小程序仍能看到提醒，而不是把消息打成失败态等人来点「重新排队」。
 */
public class ChannelUnreachableException extends RuntimeException {

    public ChannelUnreachableException(String message) {
        super(message);
    }
}
