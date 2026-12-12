package com.cuzdan.group.client;

/**
 * auth-service'in /internal/users yanıtı (UserSummaryResponse). Durum String tutulur: auth-service yeni bir durum
 * eklerse burada JSON çözümü kırılmasın (servisler bağımsız dağıtılır).
 */
public record AuthUserSummary(Long id, String firstName, String lastName, String email, String status) {

    public static final String ACTIVE = "ACTIVE";

    /** Üye satırına yazılan görünen ad. */
    public String fullName() {
        return (firstName + " " + lastName).strip();
    }
}
