package com.cuzdan.auth.controller;

import com.cuzdan.auth.dto.response.UserContactResponse;
import com.cuzdan.auth.dto.response.UserSummaryResponse;
import com.cuzdan.auth.service.InternalUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Servisler arası uç noktalar (plan §5.1 S1, S2, S4, S5). X-Internal-Api-Key ile korunur
 * (common-lib InternalApiKeyFilter); gateway /internal/** isteklerini dışarıya 404 ile kapatır.
 * Yanıt şekilleri group-service ve notification-service'in Feign istemcileriyle sözleşmedir.
 */
@Tag(name = "Internal - Users", description = "Yalnızca servisler arası çağrılar")
@RestController
@RequestMapping("/internal/users")
@RequiredArgsConstructor
public class InternalUserController {

    /** Tek sorguda en fazla bu kadar id: sınırsız IN (...) listesi veritabanını yorar. */
    static final int MAX_BATCH_SIZE = 100;

    private final InternalUserService internalUserService;

    @Operation(summary = "Kullanıcı özeti")
    @GetMapping("/{id:\\d+}")
    public UserSummaryResponse getById(@PathVariable Long id) {
        return internalUserService.getSummary(id);
    }

    @Operation(summary = "E-posta bildirimi için iletişim bilgisi (S4)")
    @GetMapping("/{id:\\d+}/contact")
    public UserContactResponse getContact(@PathVariable Long id) {
        return internalUserService.getContact(id);
    }

    @Operation(summary = "Toplu kullanıcı özeti (S2)",
            description = "İstenen sırayla döner; bulunamayan id'ler atlanır. En fazla 100 id.")
    @GetMapping("/batch")
    public List<UserSummaryResponse> getBatch(
            @RequestParam @Size(max = MAX_BATCH_SIZE, message = "En fazla 100 id gönderilebilir") List<Long> ids) {
        return internalUserService.getSummaries(ids);
    }

    @Operation(summary = "E-posta ile kullanıcı (S1)", description = "Kayıtlı değilse 404 RESOURCE_NOT_FOUND")
    @GetMapping("/by-email")
    public UserSummaryResponse getByEmail(
            @RequestParam @NotBlank @Email(message = "Geçerli bir e-posta adresi giriniz") String email) {
        return internalUserService.getByEmail(email.trim());
    }

    @Operation(summary = "Aktif kullanıcı id'leri (S5, duyuru dağıtımı)")
    @GetMapping("/active-ids")
    public List<Long> getActiveIds() {
        return internalUserService.getActiveIds();
    }
}
