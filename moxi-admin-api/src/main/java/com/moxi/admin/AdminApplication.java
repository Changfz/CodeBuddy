package com.moxi.admin;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(scanBasePackages = "com.moxi")
@MapperScan({"com.moxi.system.mapper", "com.moxi.member.mapper", "com.moxi.goods.mapper",
        "com.moxi.account.mapper", "com.moxi.order.mapper", "com.moxi.pay.mapper",
        "com.moxi.appointment.mapper", "com.moxi.marketing.mapper",
        "com.moxi.message.mapper"})
public class AdminApplication {
    public static void main(String[] args) {
        SpringApplication.run(AdminApplication.class, args);
    }
}
