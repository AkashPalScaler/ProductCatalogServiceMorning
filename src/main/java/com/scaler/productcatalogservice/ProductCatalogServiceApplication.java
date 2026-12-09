package com.scaler.productcatalogservice;

import com.scaler.productcatalogservice.dtos.GroqChatResponseDto;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.resilience.annotation.EnableResilientMethods;

@EnableResilientMethods
@SpringBootApplication
public class ProductCatalogServiceApplication {

    public static void main(String[] args) {

        SpringApplication.run(ProductCatalogServiceApplication.class, args);
    }

}
// mvnrepository.com