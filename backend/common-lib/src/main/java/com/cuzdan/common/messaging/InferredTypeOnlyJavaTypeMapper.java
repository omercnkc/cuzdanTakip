package com.cuzdan.common.messaging;

import java.util.LinkedHashMap;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.type.TypeFactory;

/**
 * JSON gövdesinin hangi Java tipine açılacağını YALNIZCA tüketicinin bildiği tipten çıkarır; mesajdaki
 * {@code __TypeId__} başlığına (üreticinin sınıf adı) hiç bakmaz.
 *
 * <ul>
 *   <li>Dinleyici metodu parametresi ({@code EventEnvelope<KendiTipim>}) ya da {@code fromMessage(m, tipReferansı)}
 *       varsa o tip kullanılır.</li>
 *   <li>Yoksa (ör. birden çok olay tipi taşıyan kuyrukta ham {@code Message} alan dinleyici) gövde {@code Map}'e
 *       açılır; dinleyici asıl dönüşümü olay tipine bakarak kendisi yapar.</li>
 * </ul>
 * Neden: servisler birbirinin sınıflarını bilmez; başlıktaki sınıf adına göre nesne oluşturmak ise "güvenilir
 * paket" listesi gerektirir ve dışarıdan gelen bir adla sınıf yüklemek güvenlik riskidir. Aynı sebeple gönderirken
 * de sınıf adı başlığa yazılmaz.
 */
public class InferredTypeOnlyJavaTypeMapper extends DefaultJacksonJavaTypeMapper {

    private static final JavaType MAP = TypeFactory.createDefaultInstance()
            .constructMapType(LinkedHashMap.class, String.class, Object.class);

    @Override
    public JavaType toJavaType(MessageProperties properties) {
        JavaType inferred = getInferredType(properties);
        return inferred != null ? inferred : MAP;
    }

    @Override
    public Class<?> toClass(MessageProperties properties) {
        return toJavaType(properties).getRawClass();
    }

    @Override
    public void fromJavaType(JavaType javaType, MessageProperties properties) {
        // Bilinçli olarak boş: üreticinin sınıf adı mesaja yazılmaz
    }

    @Override
    public void fromClass(Class<?> clazz, MessageProperties properties) {
        // Bilinçli olarak boş
    }
}
