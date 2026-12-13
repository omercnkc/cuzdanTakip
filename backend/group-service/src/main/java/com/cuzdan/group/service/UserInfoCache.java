package com.cuzdan.group.service;

import com.cuzdan.group.client.AuthUserSummary;
import com.cuzdan.group.config.AuthClientProperties;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * auth-service'ten alınan kullanıcı özetlerinin Redis cache'i: {@code group:user-info:{userId}} → JSON, TTL 1 saat
 * (plan §10). {@code user.updated} ve {@code user.deactivated} olaylarında (6.5) {@link #evict} ile silinir.
 * <p>
 * Cache bir hızlandırıcıdır, doğruluk kaynağı değil: Redis'e ulaşılamazsa hata fırlatılmaz, "cache'te yok"
 * sayılıp auth-service'e gidilir.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserInfoCache {

    static final String PREFIX = "group:user-info:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final AuthClientProperties props;

    /** Cache'te bulunanlar (id → özet); MGET ile tek gidiş-dönüş. */
    public Map<Long, AuthUserSummary> getAll(Collection<Long> ids) {
        Map<Long, AuthUserSummary> found = new HashMap<>();
        if (ids.isEmpty()) {
            return found;
        }
        List<Long> idList = List.copyOf(ids);
        try {
            List<String> values = redis.opsForValue().multiGet(idList.stream().map(UserInfoCache::key).toList());
            for (int i = 0; values != null && i < idList.size(); i++) {
                String json = values.get(i);
                if (json != null) {
                    found.put(idList.get(i), objectMapper.readValue(json, AuthUserSummary.class));
                }
            }
        } catch (DataAccessException | JacksonException ex) {
            log.warn("Kullanıcı cache'i okunamadı, auth-service'e gidilecek: {}", ex.getMessage());
        }
        return found;
    }

    public void putAll(Collection<AuthUserSummary> users) {
        try {
            for (AuthUserSummary user : users) {
                redis.opsForValue().set(key(user.id()), objectMapper.writeValueAsString(user), props.cacheTtl());
            }
        } catch (DataAccessException | JacksonException ex) {
            log.warn("Kullanıcı cache'ine yazılamadı: {}", ex.getMessage());
        }
    }

    public void evict(Long userId) {
        try {
            redis.delete(key(userId));
        } catch (DataAccessException ex) {
            log.warn("Kullanıcı cache'i silinemedi: userId={}, {}", userId, ex.getMessage());
        }
    }

    static String key(Long userId) {
        return PREFIX + userId;
    }

    static List<List<Long>> chunks(List<Long> ids, int size) {
        List<List<Long>> result = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += size) {
            result.add(ids.subList(i, Math.min(i + size, ids.size())));
        }
        return result;
    }
}
