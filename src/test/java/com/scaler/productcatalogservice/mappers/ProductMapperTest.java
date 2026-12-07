package com.scaler.productcatalogservice.mappers;

import com.scaler.productcatalogservice.dtos.CategoryDto;
import com.scaler.productcatalogservice.dtos.ProductDto;
import com.scaler.productcatalogservice.models.Category;
import com.scaler.productcatalogservice.models.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

public class ProductMapperTest {
    //toDto
    private ProductMapper productMapper;

    @BeforeEach
    void setUp() {
        productMapper = new ProductMapper();
    }

    @Test
    @DisplayName("ProductMapper.toDto copies the fields and category to dto successfully")
    public void toDto_product_copiesFieldsAndCatgeoryToDtoSuccessfully() {
        //Arrange

        Category category = new Category();
        UUID categoryId = UUID.randomUUID();
        category.setId(categoryId);
        category.setName("Apple");
        UUID productId = UUID.randomUUID();
        Product product = new Product();
        product.setId(productId);
        product.setName("Macbook Pro");
        product.setDescription("14 inch Macbook Pro with nano display");
        product.setCategory(category);

        // Act
        ProductDto productDto = productMapper.toDto(product);

        // Assert
        assertThat(productDto.getId()).isEqualTo(productId);
        assertThat(productDto.getName()).isEqualTo("Macbook Pro");
        assertThat(productDto.getDescription()).isEqualTo("14 inch Macbook Pro with nano display");
        assertThat(productDto.getCategory().getName()).isEqualTo("Apple");
    }

    @Test
    @DisplayName("ProductMapper.toDto with product having no category set should copy null category")
    public void toDto_productHavingNoCategorySet_ShouldCopyNullCategory() {

        Product product = new Product();
        UUID productId = UUID.randomUUID();
        product.setId(productId);
        product.setName("Macbook Pro");

        ProductDto productDto = productMapper.toDto(product);
        assertThat(productDto.getId()).isEqualTo(productId);
        assertThat(productDto.getName()).isEqualTo("Macbook Pro");
        assertThat(productDto.getDescription()).isNull();
    }

    @Test
    @DisplayName("applyPatch with only name set changes only the name")
    public void applyPatch_onlyNameSet_ChangesOnlyName() {
        Date createdAt = new Date(1000L);
        Product existing = new Product();
        UUID productId = UUID.randomUUID();
        existing.setId(productId);
        existing.setCreatedAt(createdAt);
        existing.setName("Old name");
        existing.setDescription("Old description");
        existing.setPrice(new BigDecimal("10.00"));
        existing.setImageUrl("old.png");

        ProductDto patch = new ProductDto();
        patch.setName("New name");

        Product result = productMapper.applyPatch(existing, patch);

        assertThat(result.getName()).isEqualTo("New name");
        assertThat(result.getDescription()).isEqualTo("Old description");
        assertThat(result.getPrice()).isEqualByComparingTo("10.00");
        assertThat(result.getImageUrl()).isEqualTo("old.png");
        assertThat(result.getId()).isEqualTo(productId);
        assertThat(result.getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    @DisplayName("applyPatch with several fields set changes all of them")
    public void applyPatch_severalFieldsSet_ChangesAllOfThem() {
        Product existing = new Product();
        existing.setName("Old name");
        existing.setDescription("Old description");
        existing.setPrice(new BigDecimal("10.00"));
        existing.setImageUrl("old.png");

        ProductDto patch = new ProductDto();
        patch.setDescription("New description");
        patch.setPrice(new BigDecimal("99.99"));

        Product result = productMapper.applyPatch(existing, patch);

        assertThat(result.getName()).isEqualTo("Old name");
        assertThat(result.getDescription()).isEqualTo("New description");
        assertThat(result.getPrice()).isEqualByComparingTo("99.99");
        assertThat(result.getImageUrl()).isEqualTo("old.png");
    }

    @Test
    @DisplayName("applyPatch with an empty patch changes nothing")
    public void applyPatch_emptyPatch_ChangesNothing() {
        Product existing = new Product();
        existing.setName("Old name");
        existing.setDescription("Old description");
        existing.setPrice(new BigDecimal("10.00"));
        existing.setImageUrl("old.png");

        ProductDto patch = new ProductDto();

        Product result = productMapper.applyPatch(existing, patch);

        assertThat(result.getName()).isEqualTo("Old name");
        assertThat(result.getDescription()).isEqualTo("Old description");
        assertThat(result.getPrice()).isEqualByComparingTo("10.00");
        assertThat(result.getImageUrl()).isEqualTo("old.png");
    }

    @Test
    @DisplayName("applyPatch with category set replaces the category and leaves other fields alone")
    public void applyPatch_categorySet_ReplacesCategoryOnly() {
        Category oldCategory = new Category();
        oldCategory.setName("Old category");
        Product existing = new Product();
        existing.setName("Old name");
        existing.setCategory(oldCategory);

        CategoryDto categoryDto = new CategoryDto();
        categoryDto.setName("Apple");
        categoryDto.setDescription("Fruits");
        ProductDto patch = new ProductDto();
        patch.setCategory(categoryDto);

        Product result = productMapper.applyPatch(existing, patch);

        assertThat(result.getName()).isEqualTo("Old name");
        assertThat(result.getCategory().getName()).isEqualTo("Apple");
        assertThat(result.getCategory().getDescription()).isEqualTo("Fruits");
    }
}
