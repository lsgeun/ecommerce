package io.github.lsgeun.ecommerce.order.domain;

import io.github.lsgeun.ecommerce.common.exception.business.InvalidDomainStateException;
import io.github.lsgeun.ecommerce.support.annotation.UnitTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@UnitTest
class OrderUnitTest {

    private Order createOrder() {
        return Order.create(1L, List.of(OrderItem.create("P001", "테스트상품", 10_000L, 1)));
    }

    @Nested
    @DisplayName("cancel")
    class Cancel {

        @Test
        @DisplayName("성공: 생성된 주문을 취소하면 CANCELLED 상태가 된다")
        void 생성된_주문이면_취소_상태로_변경() {
            // given
            Order order = createOrder();

            // when
            order.cancel();

            // then
            assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        }

        @Test
        @DisplayName("실패: 이미 취소된 주문을 다시 취소하면 예외가 발생하고 CANCELLED 상태를 유지한다")
        void 이미_취소된_주문이면_예외() {
            // given
            Order order = createOrder();
            order.cancel();

            // when & then
            assertThatThrownBy(order::cancel)
                .isInstanceOf(InvalidDomainStateException.class);
            assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        }
    }
}
