package com.scaler.productcatalogservice.services;

import com.scaler.productcatalogservice.mappers.ProductMapper;
import com.scaler.productcatalogservice.models.Product;
import com.scaler.productcatalogservice.models.State;
import com.scaler.productcatalogservice.repositories.CategoryRepository;
import com.scaler.productcatalogservice.repositories.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class StorageProductServiceTest {
    @Mock
    private ProductRepository productRepo; // ProductRepoMock.save() { return {product};}
    @Mock
    private CategoryRepository categoryRepo;
    @Mock
    private ProductMapper productMapper;

    @InjectMocks
    private StorageProductService storageProductService; // new StorageProductService(new ProductRepoMock(), new categoryRepoMock(), ...)

    @Test
    void creatProduct_cliendSendsId_savesItWithIdAndDates(){
        Product input = new Product();
        input.setId(UUID.randomUUID());
        input.setName("Mascara");

        //Stub : Setup what mock should return
        when(productRepo.save(any(Product.class))).thenAnswer(call -> call.getArgument(0));

        Product result = storageProductService.createProduct(input);

        //After mock returned by service function return processed output correctly
        assertThat(result.getName()).isEqualTo("Mascara");

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);

        //Mock : Did my productRepo stub got called and if it did was the input correct
        verify(productRepo).save(captor.capture());
        assertThat(captor.getValue().getId()).isNull();
        assertThat(captor.getValue().getCreatedAt()).isNotNull();
        assertThat(captor.getValue().getLastUpdatedAt()).isNotNull();
    }

    @Test
    void searchProducts_onlyMinPrice_filtersCorrectlyByMinPrice(){
        Pageable pageable = PageRequest.of(0, 10);
        storageProductService.searchProducts(new BigDecimal("100"), null, pageable);

        //Matcher rule: if one value in the call uses a matcher (eq, any), all values in that call must use one.
        verify(productRepo).findByPriceBetweenAndState(eq(new BigDecimal("100")), any(BigDecimal.class), eq(State.ACTIVE), eq(pageable));
    }

    @Test
    void createProduct_weakTest_onlyChecksThatSaveWasCalled() {
        storageProductService.createProduct(new Product());

        verify(productRepo).save(any());
    }
}
// Break till 8:43 AM