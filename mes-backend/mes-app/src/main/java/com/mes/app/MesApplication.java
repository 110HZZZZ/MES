package com.mes.app;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "com.mes")
@EnableScheduling
@MapperScan({"com.mes.modeling.mapper", "com.mes.fsm.mapper", "com.mes.qtime.mapper", "com.mes.posting.outbox.mapper"})
public class MesApplication {

    public static void main(String[] args) {
        SpringApplication.run(MesApplication.class, args);
    }
}
