package com.cuzdan.notification.controller;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.notification.dto.request.EchoRequest;
import com.cuzdan.notification.dto.response.PingResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Faz 0 altyapı testi: gateway yönlendirmesi, Eureka keşfi ve standart hata formatı.
 * Herkese açıktır (common-lib varsayılan açık yolları: /api/&#42;/ping/**).
 */
@Tag(name = "Ping", description = "Altyapı kontrolü")
@RestController
@RequestMapping("/api/notification/ping")
public class PingController {

    private final String serviceName;

    public PingController(@Value("${spring.application.name}") String serviceName) {
        this.serviceName = serviceName;
    }

    @Operation(summary = "Servis ayakta mı?")
    @GetMapping
    public PingResponse ping() {
        return new PingResponse(serviceName, "UP", Instant.now());
    }

    @Operation(summary = "Bilerek 404 fırlatır (standart ErrorResponse denemesi)")
    @GetMapping("/error")
    public PingResponse error() {
        throw new ResourceNotFoundException(CommonErrorCode.RESOURCE_NOT_FOUND, "Deneme kaydı");
    }

    @Operation(summary = "Gövdeyi doğrular ve geri döner (validationErrors denemesi)")
    @PostMapping("/echo")
    public EchoRequest echo(@Valid @RequestBody EchoRequest request) {
        return request;
    }
}
