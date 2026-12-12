package com.cuzdan.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cuzdan.group.repository.ExpenseGroupRepository;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InviteCodeGeneratorTest {

    /** V1 şemasındaki CHECK ile aynı desen. */
    private static final String SCHEMA_PATTERN = "^[A-HJ-NP-Z2-9]{8}$";

    @Mock
    private ExpenseGroupRepository groupRepository;
    @InjectMocks
    private InviteCodeGenerator generator;

    @Test
    void alfabeSemadakiKumeyleAyniVeKarisanKarakterYok() {
        assertThat(InviteCodeGenerator.ALPHABET).hasSize(32).doesNotContain("0", "O", "1", "I");
        assertThat(InviteCodeGenerator.ALPHABET.chars().distinct().count()).isEqualTo(32);
    }

    @Test
    void uretilenKodlarSemaDesenineUyarVeTekrarlanmaz() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            String code = generator.generate();
            assertThat(code).matches(SCHEMA_PATTERN);
            codes.add(code);
        }
        // 32^8 olasılıkta 1000 kodda çakışma ihtimali ~ 1000² / (2 · 1,1·10¹²) ≈ 5·10⁻⁷
        assertThat(codes).hasSize(1_000);
    }

    @Test
    void kullanilanKodGelirseYenisiDenenir() {
        given(groupRepository.existsByInviteCode(anyString())).willReturn(true, true, false);

        assertThat(generator.generateUnique()).matches(SCHEMA_PATTERN);
        verify(groupRepository, times(3)).existsByInviteCode(anyString());
    }

    @Test
    void onDenemedeBulunamazsaVazgecer() {
        given(groupRepository.existsByInviteCode(anyString())).willReturn(true);

        assertThatThrownBy(generator::generateUnique).isInstanceOf(IllegalStateException.class);
        verify(groupRepository, times(10)).existsByInviteCode(anyString());
    }
}
