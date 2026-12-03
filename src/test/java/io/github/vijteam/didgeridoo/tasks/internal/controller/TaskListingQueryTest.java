package io.github.vijteam.didgeridoo.tasks.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.vijteam.didgeridoo.shared.ApplicationException;

import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

import java.time.Instant;

class TaskListingQueryTest {
    @Test
    void todayUsesLocalMidnightAcrossDaylightSavingTransition() {
        var query = new LinkedMultiValueMap<String, String>();
        query.add("deadlinePeriod", "today");
        query.add("zoneId", "Europe/Berlin");
        var filter = TaskListingQuery.parse(query, Instant.parse("2026-03-29T12:00:00Z")).filter();
        assertEquals(Instant.parse("2026-03-28T23:00:00Z"), filter.from());
        assertEquals(Instant.parse("2026-03-29T22:00:00Z"), filter.until());
    }

    @Test
    void currentWeekStartsMondayAndRequiresAnExplicitZone() {
        var query = new LinkedMultiValueMap<String, String>();
        var now = Instant.parse("2026-12-06T22:00:00Z");
        query.add("deadlinePeriod", "week");
        assertThrows(ApplicationException.class, () -> TaskListingQuery.parse(query, now));
        query.add("zoneId", "Europe/Moscow");
        var filter = TaskListingQuery.parse(query, now).filter();
        assertEquals(Instant.parse("2026-12-06T21:00:00Z"), filter.from());
        assertEquals(Instant.parse("2026-12-13T21:00:00Z"), filter.until());
    }
}
