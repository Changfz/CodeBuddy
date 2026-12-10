package com.moxi.app;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.moxi")
@MapperScan({"com.moxi.member.mapper", "com.moxi.account.mapper", "com.moxi.goods.mapper",
        "com.moxi.order.mapper", "com.moxi.appointment.mapper",
        "com.moxi.marketing.mapper"})
public class AppApplication {
    public static void main(String[] args) {
        SpringApplication.run(AppApplication.class, args);
    }
}
