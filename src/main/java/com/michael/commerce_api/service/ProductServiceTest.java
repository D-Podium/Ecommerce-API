package com.michael.commerce.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock ProductRepository productRepository;
    @InjectMocks ProductService productService;

    @Test
    void create_trimsName() {
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = productService.create(
                new ProductRequest("  Tecno Spark ", "desc", new BigDecimal("120000.00"), 40));

        assertThat(response.name()).isEqualTo("Tecno Spark");
        assertThat(response.stockQuantity()).isEqualTo(40);
    }

    @Test
    void list_capsPageSize_andFallsBackToSafeSortField() {
        when(productRepository.search(eq(""), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        productService.list(null, 0, 9999, "hacked", "asc");

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).search(eq(""), captor.capture());
        assertThat(captor.getValue().getPageSize()).isEqualTo(50);
        assertThat(captor.getValue().getSort().getOrderFor("createdAt")).isNotNull();
        assertThat(captor.getValue().getSort().getOrderFor("hacked")).isNull();
    }

    @Test
    void getById_unknownId_throwsNotFound() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}