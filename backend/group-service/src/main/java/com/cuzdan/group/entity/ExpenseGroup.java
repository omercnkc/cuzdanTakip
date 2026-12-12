package com.cuzdan.group.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Ortak harcama grubu (plan §7.3). Tablo adı {@code expense_groups}: MySQL 8'de GROUPS ayrılmış kelime.
 * <p>
 * {@code ownerId} kolay erişim için kopyadır; asıl yetki kaynağı {@link GroupMember} satırındaki OWNER rolüdür
 * (devirde ikisi aynı işlemde değişir). Enum ve CHAR kolonlarında @JdbcTypeCode: Hibernate'in MySQL için
 * varsayılanları (ENUM, VARCHAR) ddl-auto=validate'te şemayla uyuşmazdı.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "expense_groups")
public class ExpenseGroup extends BaseEntity {

    public static final String DEFAULT_CURRENCY = "TRY";

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 255)
    private String description;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "invite_code", nullable = false, length = 8)
    private String inviteCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private GroupStatus status;

    @Version
    private long version;

    public ExpenseGroup(String name, String description, Long ownerId, String inviteCode) {
        this.name = name;
        this.description = description;
        this.ownerId = ownerId;
        this.inviteCode = inviteCode;
        this.currency = DEFAULT_CURRENCY;
        this.status = GroupStatus.ACTIVE;
    }

    public void rename(String name, String description) {
        this.name = name;
        this.description = description;
    }

    /** Eski kod anında geçersiz olur: tablo kodla aranır ve eski değer hiçbir satırda kalmaz. */
    public void changeInviteCode(String inviteCode) {
        this.inviteCode = inviteCode;
    }

    /** Kopya alan; asıl rol değişimi GroupMember satırlarında aynı işlem içinde yapılır. */
    public void changeOwner(Long newOwnerId) {
        this.ownerId = newOwnerId;
    }

    public void archive() {
        this.status = GroupStatus.ARCHIVED;
    }

    public boolean isActive() {
        return status == GroupStatus.ACTIVE;
    }
}
