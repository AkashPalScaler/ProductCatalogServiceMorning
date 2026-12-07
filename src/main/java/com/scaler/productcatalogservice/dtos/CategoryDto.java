package com.scaler.productcatalogservice.dtos;

import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Setter
@Getter
public class CategoryDto {
    private UUID id;
    private String name;
    private String description;
}
