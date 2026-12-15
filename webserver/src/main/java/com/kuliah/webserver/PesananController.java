package com.kuliah.webserver;

import com.kuliah.webserver.Dtos.DataResponse;
import com.kuliah.webserver.Dtos.OrderDetail;
import com.kuliah.webserver.Dtos.OrderListResponse;
import com.kuliah.webserver.PesananService.CreatedOrderResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pesanan")
public class PesananController {

    private final PesananService pesananService;

    public PesananController(PesananService pesananService) {
        this.pesananService = pesananService;
    }

    @GetMapping
    public OrderListResponse listOrders(HttpServletRequest request) {
        return pesananService.listOrders(request.getParameterMap());
    }

    @GetMapping("/{id}")
    public DataResponse<OrderDetail> getOrderDetail(@PathVariable("id") String id) {
        return new DataResponse<>(pesananService.getOrderDetail(id));
    }

    @PostMapping
    public ResponseEntity<DataResponse<OrderDetail>> createOrder(HttpServletRequest request) {
        CreatedOrderResult result = pesananService.createOrder(request);
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(result.httpStatus());
        if (result.httpStatus() == 201) {
            builder.header(HttpHeaders.LOCATION, "/api/pesanan/" + result.detail().id());
        }
        return builder.body(new DataResponse<>(result.detail()));
    }

    @PatchMapping("/{id}")
    public DataResponse<OrderDetail> updateStatus(
            @PathVariable("id") String id,
            HttpServletRequest request
    ) {
        return new DataResponse<>(pesananService.updateOrderStatus(id, request));
    }
}
