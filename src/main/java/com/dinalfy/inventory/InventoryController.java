package com.dinalfy.inventory;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class InventoryController {
    private final OrderService orders;

    InventoryController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping("/inventory/{sku}")
    OrderService.Stock stock(@PathVariable String sku) {
        return orders.stock(sku);
    }

    @GetMapping("/orders/{id}")
    OrderService.Order order(@PathVariable UUID id) {
        return orders.order(id);
    }

    @PostMapping("/orders")
    ResponseEntity<OrderService.Order> reserve(@Valid @RequestBody Reservation reservation) {
        var order = orders.reserve(reservation.sku(), reservation.quantity());
        return ResponseEntity.created(URI.create("/api/orders/" + order.id())).body(order);
    }

    @PostMapping("/orders/{id}/cancel")
    OrderService.Order cancel(@PathVariable UUID id) {
        return orders.cancel(id);
    }

    record Reservation(
            @jakarta.validation.constraints.NotNull @Pattern(regexp = "[A-Z0-9-]{1,64}") String sku,
            @Positive int quantity) {}
}
