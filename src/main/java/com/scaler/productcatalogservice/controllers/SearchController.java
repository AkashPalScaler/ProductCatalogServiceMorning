package com.scaler.productcatalogservice.controllers;

import com.scaler.productcatalogservice.dtos.ProductDto;
import com.scaler.productcatalogservice.dtos.SearchRequestDto;
import com.scaler.productcatalogservice.level4.MeaningHitDto;
import com.scaler.productcatalogservice.level4.MeaningSearchService;
import com.scaler.productcatalogservice.mappers.ProductMapper;
import com.scaler.productcatalogservice.services.SearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/products/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;
    private final ProductMapper productMapper;
    private final MeaningSearchService meaningSearchService;

    @PostMapping
    public PagedModel<ProductDto> search(@RequestBody SearchRequestDto request) {
        return new PagedModel<>(searchService.search(request).map(productMapper::toDto));
    }

    @GetMapping
    public PagedModel<ProductDto> searchByAddress(SearchRequestDto request) {
        return new PagedModel<>(searchService.search(request).map(productMapper::toDto));
    }

    @GetMapping("/meaning")
    public List<MeaningHitDto> meaning(@RequestParam String query) {
        return meaningSearchService.search(query, 5);
    }
}
