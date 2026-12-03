package com.preber.erpcommon;

import org.springframework.boot.SpringApplication;

public class TestErpCommonApplication {

    public static void main(String[] args) {
        SpringApplication.from(ErpCommonApplication::main).with(TestcontainersConfiguration.class).run(args);
    }

}
