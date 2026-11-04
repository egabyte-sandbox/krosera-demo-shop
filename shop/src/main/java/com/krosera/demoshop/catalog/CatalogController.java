package com.krosera.demoshop.catalog;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class CatalogController {

    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    public List<Product> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size) {
        return catalog.page(page, size);
    }

    @GetMapping("/search")
    public List<Product> search(@RequestParam String q) {
        return catalog.search(q);
    }
}
