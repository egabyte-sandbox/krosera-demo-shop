package com.krosera.demoshop.order;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private final AtomicLong ids = new AtomicLong(1000);

    public Order create(OrderRequest request) {
        String address = AddressNormalizer.normalize(request.address());
        LocalDate delivery = DeliveryDateParser.parse(request.deliveryDate());
        Order order = new Order(ids.incrementAndGet(), request.customer(), address, delivery, request.items());
        log.info("Order {} created for {} with {} item(s), delivery {}", order.id(), order.customer(),
                order.items().size(), delivery);
        return order;
    }
}
