package app.adapter.in.web;

import app.domain.Order;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The orders of the sample design, without storage. */
@RestController
@RequestMapping("/v1/orders")
class OrderController {

  @GetMapping
  List<Order> list() {
    return List.of();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  Order place(@RequestBody NewOrder order) {
    return new Order(UUID.randomUUID(), order.quantity());
  }

  @GetMapping("/{id}")
  Order get(@PathVariable UUID id) {
    return new Order(id, 1);
  }

  record NewOrder(int quantity) {}
}
