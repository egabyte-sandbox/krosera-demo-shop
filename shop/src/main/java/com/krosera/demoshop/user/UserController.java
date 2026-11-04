package com.krosera.demoshop.user;

import com.krosera.demoshop.logging.BusinessTx;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class UserController {

    public record RegisterRequest(String name, LocalDate birthDate) {
    }

    public record LoginRequest(String name) {
    }

    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> register(@RequestBody RegisterRequest request) {
        long id = users.register(request.name(), request.birthDate());
        BusinessTx.setIfAbsent(BusinessTx.applicationNo(id));
        return Map.of("id", id);
    }

    @PostMapping("/login")
    public Map<String, String> login(@RequestBody LoginRequest request) {
        users.login(request.name());
        return Map.of("status", "ok");
    }
}
