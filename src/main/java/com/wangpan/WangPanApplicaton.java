package com.wangpan;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@EnableAsync
@SpringBootApplication(scanBasePackages = {"com.wangpan"})
@EnableTransactionManagement
@EnableScheduling
@MapperScan("com.wangpan.mapper") // 指定 Mapper 所在的包
public class WangPanApplicaton {
    public static void main(String[] args) {
        SpringApplication.run(WangPanApplicaton.class,args);
    }
}
