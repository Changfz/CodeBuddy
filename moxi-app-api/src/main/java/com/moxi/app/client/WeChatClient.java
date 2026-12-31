package com.moxi.app.client;

public interface WeChatClient {
    String getOpenid(String code);

    /**
     * 用小程序 getPhoneNumber 回调里的 code 换取手机号。
     * 换不到时返回 null，由调用方提示用户重试或手动输入。
     */
    String getPhoneNumber(String code);
}
