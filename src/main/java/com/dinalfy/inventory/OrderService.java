package com.dinalfy.inventory;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class OrderService {
    private final JdbcClient jdbc;

    OrderService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Stock stock(String sku) {
        return jdbc.sql("SELECT sku, available FROM inventory WHERE sku = :sku")
                .param("sku", sku)
                .query((row, index) -> new Stock(row.getString("sku"), row.getInt("available")))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown SKU"));
    }

    Order order(UUID id) {
        return jdbc.sql("SELECT id, sku, quantity, status FROM purchase_order WHERE id = :id")
                .param("id", id)
                .query((row, index) -> new Order(row.getObject("id", UUID.class), row.getString("sku"),
                        row.getInt("quantity"), Status.valueOf(row.getString("status"))))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown order"));
    }

    @Transactional
    public Order reserve(String sku, int quantity) {
        int updated = jdbc.sql("""
                UPDATE inventory
                SET available = available - :quantity
                WHERE sku = :sku AND available >= :quantity
                """)
                .param("sku", sku)
                .param("quantity", quantity)
                .update();

        if (updated == 0) {
            stock(sku);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock");
        }

        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO purchase_order (id, sku, quantity, status)
                VALUES (:id, :sku, :quantity, 'RESERVED')
                """)
                .param("id", id)
                .param("sku", sku)
                .param("quantity", quantity)
                .update();
        return new Order(id, sku, quantity, Status.RESERVED);
    }

    @Transactional
    public Order cancel(UUID id) {
        int updated = jdbc.sql("""
                UPDATE purchase_order SET status = 'CANCELLED'
                WHERE id = :id AND status = 'RESERVED'
                """)
                .param("id", id)
                .update();

        Order current = order(id);
        if (updated == 1) {
            jdbc.sql("UPDATE inventory SET available = available + :quantity WHERE sku = :sku")
                    .param("quantity", current.quantity())
                    .param("sku", current.sku())
                    .update();
        }
        return current;
    }

    enum Status { RESERVED, CANCELLED }
    record Stock(String sku, int available) {}
    record Order(UUID id, String sku, int quantity, Status status) {}
}
