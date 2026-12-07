package com.scaler.productcatalogservice.repositories;

import com.scaler.productcatalogservice.models.Product;
import com.scaler.productcatalogservice.models.State;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {
    Optional<Product> findByIdAndState(UUID id, State state);
    List<Product> findAllByState(State state);
    Page<Product> findAllByState(State state, Pageable pageable);
    Page<Product> findByPriceBetweenAndState(BigDecimal minPrice, BigDecimal maxPrice, State state, Pageable pageable);
}
// productRepository.save
// .findById()