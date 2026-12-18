package com.krosera.demoshop.order;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    /** The delivery date as the form sent it, so a wrong result can be compared with its input. */
    static final String DELIVERY_DATE_INPUT = "delivery_date_input";
    /** The delivery date the order was accepted with (ISO). */
    static final String DELIVERY_DATE = "delivery_date";
    private static final Pattern LOGGABLE_INPUT = Pattern.compile("[0-9A-Za-z/.: -]{1,32}");
    private final AtomicLong ids = new AtomicLong(1000);

    public Order create(OrderRequest request) {
        if (request.address() == null || request.address().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "shipping address is required");
        }
        String address = AddressNormalizer.normalize(request.address());
        // RequestLogFilter clears the MDC after the request, so a rejected date also reaches the error record.
        String input = request.deliveryDate();
        if (input != null && LOGGABLE_INPUT.matcher(input).matches()) {
            MDC.put(DELIVERY_DATE_INPUT, input);
        }
        LocalDate delivery = DeliveryDateParser.parse(input);
        MDC.put(DELIVERY_DATE, delivery.toString());
        Order order = new Order(ids.incrementAndGet(), request.customer(), address, delivery, request.items());
        log.info("Order {} created for {} with {} item(s), delivery {}", order.id(), order.customer(),
                order.items().size(), delivery);
        return order;
    }
}
