package io.github.lsgeun.ecommerce.integration;

import io.github.lsgeun.ecommerce.common.exception.business.InvalidDomainFieldException;
import io.github.lsgeun.ecommerce.order.application.OrderSimpleService;
import io.github.lsgeun.ecommerce.order.domain.Order;
import io.github.lsgeun.ecommerce.order.domain.OrderItem;
import io.github.lsgeun.ecommerce.order.domain.OrderStatus;
import io.github.lsgeun.ecommerce.order.infrastructure.OrderJpaRepository;
import io.github.lsgeun.ecommerce.product.domain.Product;
import io.github.lsgeun.ecommerce.product.infrastructure.ProductJpaRepository;
import io.github.lsgeun.ecommerce.support.annotation.IntegrationTest;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 취소 트랜잭션이 실제로 커밋되거나 롤백된 결과를 확인해야 하므로 @Transactional을 쓰지 않고 직접 정리한다.
@SpringBootTest
@AutoConfigureMockMvc
@IntegrationTest
@RequiredArgsConstructor
class CancelOrderIntegrationTest {

    private static final String FIRST_PRODUCT_NUMBER = "P-CANCEL-1";
    private static final String SECOND_PRODUCT_NUMBER = "P-CANCEL-2";

    private final MockMvc mockMvc;
    private final OrderSimpleService orderSimpleService;
    private final OrderJpaRepository orderJpaRepository;
    private final ProductJpaRepository productJpaRepository;

    @AfterEach
    void cleanUp() {
        orderJpaRepository.deleteAll();
        productJpaRepository.deleteAll();
    }

    private Long saveProduct(String number, int stock) {
        return productJpaRepository.save(Product.create(number, "취소상품", 10_000L, stock)).getId();
    }

    private Long saveOrder(OrderItem... items) {
        return orderJpaRepository.save(Order.create(1L, Arrays.asList(items))).getId();
    }

    private OrderItem createItem(String productNumber, int quantity) {
        return OrderItem.create(productNumber, "취소상품", 10_000L, quantity);
    }

    private int findStock(Long productId) {
        return productJpaRepository.findById(productId).orElseThrow().getStock();
    }

    private OrderStatus findStatus(Long orderId) {
        return orderJpaRepository.findById(orderId).orElseThrow().getStatus();
    }

    @Nested
    @DisplayName("주문 취소")
    class CancelOrder {

        @Test
        @DisplayName("성공: 주문을 취소하면 200과 CANCELLED 상태를 반환하고 주문한 모든 상품의 재고를 복구한다")
        void 취소하면_상태_변경과_재고_복구() throws Exception {
            // given
            Long firstProductId = saveProduct(FIRST_PRODUCT_NUMBER, 5);
            Long secondProductId = saveProduct(SECOND_PRODUCT_NUMBER, 0);
            Long orderId = saveOrder(
                createItem(FIRST_PRODUCT_NUMBER, 2),
                createItem(SECOND_PRODUCT_NUMBER, 3)
            );

            // when
            mockMvc.perform(post("/orders/{id}/cancel", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.items.length()").value(2));

            // then
            assertThat(findStatus(orderId)).isEqualTo(OrderStatus.CANCELLED);
            assertThat(findStock(firstProductId)).isEqualTo(7);
            assertThat(findStock(secondProductId)).isEqualTo(3);
        }

        @Test
        @DisplayName("실패: 이미 취소된 주문을 다시 취소하면 409를 반환하고 재고를 중복으로 복구하지 않는다")
        void 이미_취소된_주문이면_409() throws Exception {
            // given
            Long productId = saveProduct(FIRST_PRODUCT_NUMBER, 5);
            Long orderId = saveOrder(createItem(FIRST_PRODUCT_NUMBER, 2));
            orderSimpleService.cancelOrder(orderId);

            // when
            mockMvc.perform(post("/orders/{id}/cancel", orderId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C004"));

            // then
            assertThat(findStatus(orderId)).isEqualTo(OrderStatus.CANCELLED);
            assertThat(findStock(productId)).isEqualTo(7);
        }

        @Test
        @DisplayName("실패: 존재하지 않는 주문을 취소하면 404를 반환한다")
        void 주문이_없으면_404() throws Exception {
            // given
            long unknownOrderId = 999_999L;

            // when & then
            mockMvc.perform(post("/orders/{id}/cancel", unknownOrderId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C001"));
        }

        @Test
        @DisplayName("실패: 일부 상품의 재고를 복구할 수 없으면 주문 상태와 먼저 복구한 재고까지 모두 롤백한다")
        void 재고_복구에_실패하면_전체_롤백() {
            // given
            Long restorableProductId = saveProduct(FIRST_PRODUCT_NUMBER, 5);
            Long fullStockProductId = saveProduct(SECOND_PRODUCT_NUMBER, Product.MAX_STOCK);
            Long orderId = saveOrder(
                createItem(FIRST_PRODUCT_NUMBER, 2),
                createItem(SECOND_PRODUCT_NUMBER, 1)
            );

            // when & then
            assertThatThrownBy(() -> orderSimpleService.cancelOrder(orderId))
                .isInstanceOf(InvalidDomainFieldException.class);
            assertThat(findStatus(orderId)).isEqualTo(OrderStatus.CREATED);
            assertThat(findStock(restorableProductId)).isEqualTo(5);
            assertThat(findStock(fullStockProductId)).isEqualTo(Product.MAX_STOCK);
        }
    }
}
