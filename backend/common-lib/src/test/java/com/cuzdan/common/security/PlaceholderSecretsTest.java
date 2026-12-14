package com.cuzdan.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class PlaceholderSecretsTest {

    private static final String EXAMPLE = "change_me_to_a_long_random_string_at_least_32_chars";

    @Test
    void envExampleValue_isDetected_andWarnedWithoutLeakingIt(CapturedOutput output) {
        assertThat(PlaceholderSecrets.warnIfPlaceholder("JWT_SECRET", EXAMPLE)).isTrue();

        assertThat(output).contains("GÜVENLİK: JWT_SECRET").doesNotContain(EXAMPLE);
    }

    @Test
    void detectionIsCaseInsensitive() {
        assertThat(PlaceholderSecrets.isPlaceholder("CHANGE_ME_internal")).isTrue();
    }

    @Test
    void realSecret_isNotWarned(CapturedOutput output) {
        assertThat(PlaceholderSecrets.warnIfPlaceholder("JWT_SECRET", "k8Qp2vZx9LmN4rT7wY1aB3cD5eF6gH0jK")).isFalse();
        assertThat(PlaceholderSecrets.isPlaceholder(null)).isFalse();

        assertThat(output).doesNotContain("GÜVENLİK");
    }
}
