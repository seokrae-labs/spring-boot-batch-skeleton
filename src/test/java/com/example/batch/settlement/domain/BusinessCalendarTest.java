package com.example.batch.settlement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BusinessCalendarTest {

    private static final BusinessCalendar CALENDAR = new BusinessCalendar(Set.of(
            LocalDate.parse("2026-05-01"),
            LocalDate.parse("2026-05-04"),
            LocalDate.parse("2026-05-05")));

    @ParameterizedTest(name = "{0} + {1} = {2}")
    @CsvSource({
            "2026-04-01, 0, 2026-04-01",
            "2026-04-01, 2, 2026-04-03",
            "2026-04-03, 1, 2026-04-06",
            "2026-04-04, 1, 2026-04-06",
            "2026-04-05, 1, 2026-04-06",
            "2026-04-02, 2, 2026-04-06",
            "2026-04-30, 1, 2026-05-06",
            "2026-04-29, 2, 2026-05-06",
            "2026-05-01, 1, 2026-05-06",
            "2026-04-01, 10, 2026-04-15"
    })
    void skipsWeekendsAndHolidays(LocalDate date, int businessDays, LocalDate expected) {
        assertThat(CALENDAR.plusBusinessDays(date, businessDays)).isEqualTo(expected);
    }

    @Test
    void rejectsNegativeBusinessDays() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> CALENDAR.plusBusinessDays(LocalDate.parse("2026-04-01"), -1));
    }

    @Test
    void ignoresLaterChangesToGivenHolidays() {
        Set<LocalDate> holidays = new HashSet<>();
        BusinessCalendar calendar = new BusinessCalendar(holidays);

        holidays.add(LocalDate.parse("2026-04-02"));

        assertThat(calendar.plusBusinessDays(LocalDate.parse("2026-04-01"), 1))
                .isEqualTo(LocalDate.parse("2026-04-02"));
    }
}
