package com.dinalfy.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:inventory;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${TEST_DATABASE_USER:sa}",
        "spring.datasource.password=${TEST_DATABASE_PASSWORD:}"
})
@AutoConfigureMockMvc
class InventoryApiTest {
    @Autowired MockMvc http;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void resetOrdersAndStock() {
        jdbc.update("DELETE FROM purchase_order");
        jdbc.update("UPDATE inventory SET available = 1 WHERE sku = 'CAT-PAD-M'");
    }

    @Test
    void reservesThenRestoresStockOnCancellationAndCanReadOrder() throws Exception {
        var response = reserve("CAT-PAD-M", 1).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RESERVED")).andReturn().getResponse();
        String location = response.getHeader("Location");
        http.perform(get(location)).andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("CAT-PAD-M"));
        stockIs(0);

        http.perform(post(location + "/cancel")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        stockIs(1);
    }

    @Test
    void concurrentBuyersCannotBothReserveTheLastItem() throws Exception {
        var statuses = concurrently(() -> reserve("CAT-PAD-M", 1)
                .andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order", Long.class)).isEqualTo(1L);
        stockIs(0);
    }

    @Test
    void concurrentCancellationsOnlyRestoreStockOnce() throws Exception {
        String location = reserve("CAT-PAD-M", 1).andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        var statuses = concurrently(() -> http.perform(post(location + "/cancel"))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactly(200, 200);
        stockIs(1);
    }

    @Test
    void exposesInvalidAndMissingInputs() throws Exception {
        reserve("CAT-PAD-M", 0).andExpect(status().isBadRequest());
        reserve("DOES-NOT-EXIST", 1).andExpect(status().isNotFound());
        reserve("CAT-PAD-M", 2).andExpect(status().isConflict());
        http.perform(post("/api/orders/" + UUID.randomUUID() + "/cancel"))
                .andExpect(status().isNotFound());
        stockIs(1);
    }

    private ResultActions reserve(String sku, int quantity) throws Exception {
        return http.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sku":"%s","quantity":%d}
                        """.formatted(sku, quantity)));
    }

    private void stockIs(int quantity) throws Exception {
        http.perform(get("/api/inventory/CAT-PAD-M")).andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(quantity));
    }

    private java.util.List<Integer> concurrently(Callable<Integer> action) throws Exception {
        var start = new CyclicBarrier(2);
        Callable<Integer> synchronizedStart = () -> {
            start.await(5, TimeUnit.SECONDS);
            return action.call();
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(synchronizedStart);
            var second = threads.submit(synchronizedStart);
            return java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
    }
}
