package com.krosera.demoshop.user;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private final AtomicLong ids = new AtomicLong(5000);

    public long register(String name, LocalDate birthDate) {
        AgeRule.check(birthDate, LocalDate.now());
        long id = ids.incrementAndGet();
        log.info("User {} registered as {}", name, id);
        return id;
    }

    public void login(String name) {
        log.info("User {} logged in", name);
    }
}
