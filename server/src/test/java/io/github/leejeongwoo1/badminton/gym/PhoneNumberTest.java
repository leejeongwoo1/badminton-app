package io.github.leejeongwoo1.badminton.gym;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumberTest {

    @ParameterizedTest
    @CsvSource({
            "021234567, 02-123-4567",
            "0212345678, 02-1234-5678",
            "02-1234-5678, 02-1234-5678",
            "0311234567, 031-123-4567",
            "031-1234-5678, 031-1234-5678",
            "01012345678, 010-1234-5678",
            "010-12345678, 010-1234-5678",
            "15881234, 1588-1234",
            "' 064-123-4567 ', 064-123-4567",
    })
    void 하이픈이_있든_없든_하이픈이_들어간_모양으로(String input, String expected) {
        assertThat(input).matches(PhoneNumber.PATTERN);
        assertThat(PhoneNumber.normalize(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "12345", "010-1234-56789", "03-123-4567", "0201234567890", "031--123-4567"})
    void 형식이_틀리면_통과하지_않는다(String input) {
        assertThat(input).doesNotMatch(PhoneNumber.PATTERN);
    }
}
