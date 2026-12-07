package com.campusscout;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@MapperScan("com.campusscout.mapper")
@SpringBootApplication
public class CampusScoutApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusScoutApplication.class, args);
    }

}
