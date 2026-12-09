package com.cuzdan.auth.mapper;

import com.cuzdan.auth.dto.response.UserContactResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.dto.response.UserSummaryResponse;
import com.cuzdan.auth.entity.User;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * User → DTO dönüşümleri. Uygulaması (UserMapperImpl) derleme anında üretilir ve Spring bean'i olur
 * (parent pom: defaultComponentModel=spring, unmappedTargetPolicy=ERROR).
 *
 * Ters yön (DTO → User) bilinçli olarak yok: kayıtta şifre hash'leme, e-posta normalleştirme ve
 * ad kırpma kuralları User.create / User.updateProfile içinde; mapper bunları atlardı.
 */
@Mapper
public interface UserMapper {

    UserResponse toResponse(User user);

    UserSummaryResponse toSummary(User user);

    List<UserSummaryResponse> toSummaries(List<User> users);

    UserContactResponse toContact(User user);
}
