package com.krosera.demoshop.order;

import java.time.LocalDate;
import java.util.List;

public record Order(long id, String customer, String address, LocalDate deliveryDate, List<OrderRequest.Item> items) {
}
