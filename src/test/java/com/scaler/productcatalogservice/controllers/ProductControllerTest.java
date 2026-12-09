package com.scaler.productcatalogservice.controllers;

import com.scaler.productcatalogservice.clients.AuthClient;
import com.scaler.productcatalogservice.mappers.ProductMapper;
import com.scaler.productcatalogservice.services.IProductService;
import com.scaler.productcatalogservice.services.PitchService;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(ProductMapper.class)
@WebMvcTest(ProductController.class)
public class ProductControllerTest {
    @MockitoBean(name = "storageProductService")
    private IProductService productService;
    @MockitoBean
    private PitchService pitchService;
    @MockitoBean(name = "dummyJsonProductService")
    private IProductService supplierService;
    @MockitoBean
    private AuthClient authClient;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void getProductById_unknownId_returns404_NotFound() throws Exception {
        mockMvc.perform(get("/products/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

}
