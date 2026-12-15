package com.kuliah.webserver;

import com.kuliah.webserver.Dtos.DataResponse;
import com.kuliah.webserver.Dtos.MenuItem;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/menu")
public class MenuController {

    private final PesananTxRepository repository;

    public MenuController(PesananTxRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public DataResponse<List<MenuItem>> getMenu() {
        return new DataResponse<>(repository.findActiveMenu());
    }
}
