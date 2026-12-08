package com.cuzdan.common.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** BaseEntity'deki @CreatedDate / @LastModifiedDate alanlarını dolduran JPA Auditing'i açar. */
@AutoConfiguration
@ConditionalOnClass(name = {
        "org.springframework.data.jpa.domain.support.AuditingEntityListener",
        "jakarta.persistence.EntityManager"})
@EnableJpaAuditing
public class CommonJpaAutoConfiguration {
}
