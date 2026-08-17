package com.zhitu;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class ZhituApplication {
    public static void main(String[] args) { SpringApplication.run(ZhituApplication.class, args); }
}
