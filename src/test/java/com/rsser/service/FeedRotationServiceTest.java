package com.rsser.service;

import com.rsser.model.AudioFileInfo;
import com.rsser.model.FeedSchedule;
import com.rsser.service.FeedRotationService.RotatedItem;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class FeedRotationServiceTest {

    private final FeedRotationService service = new FeedRotationService();

    private AudioFileInfo file(String name) {
        return new AudioFileInfo(name, name, "", "", 60, 1000, "audio/mpeg");
    }

    private FeedSchedule schedule(Instant start, String cron) {
        FeedSchedule s = new FeedSchedule();
        s.setStartDate(start);
        s.setCron(cron);
        return s;
    }

    @Test
    void emptyFilesReturnsEmpty() {
        FeedSchedule s = schedule(Instant.now().minus(Duration.ofHours(1)), "0 0 * * * *");
        assertTrue(service.getCurrentItems(s, List.of()).isEmpty());
    }

    @Test
    void beforeStartDateReturnsEmpty() {
        FeedSchedule s = schedule(Instant.now().plus(Duration.ofDays(1)), "0 0 * * * *");
        assertTrue(service.getCurrentItems(s, List.of(file("a.mp3"))).isEmpty());
    }

    @Test
    void atStartDateReturnsFirstItem() {
        // Start date is 30 minutes ago, cron fires every hour on the hour.
        // Round down to the last hour boundary, then subtract 30 min so we're
        // 30 min past the trigger -> exactly 1 trigger has fired.
        LocalDateTime lastHour = LocalDateTime.now(ZoneOffset.UTC).withMinute(0).withSecond(0).withNano(0);
        Instant start = lastHour.minusMinutes(30).toInstant(ZoneOffset.UTC);
        // Cron: every hour on the hour
        FeedSchedule s = schedule(start, "0 0 * * * *");
        List<RotatedItem> items = service.getCurrentItems(s, List.of(file("a.mp3"), file("b.mp3")));
        assertEquals(1, items.size());
        assertEquals("a.mp3", items.get(0).audio().getFileName());
    }

    @Test
    void rotatesAfterInterval() {
        // Start 2.5 hours ago, cron fires every hour -> 2 or 3 triggers depending on alignment.
        // Use a fixed start aligned to hour boundaries for predictability.
        LocalDateTime lastHour = LocalDateTime.now(ZoneOffset.UTC).withMinute(0).withSecond(0).withNano(0);
        Instant start = lastHour.minusHours(2).minusMinutes(30).toInstant(ZoneOffset.UTC);
        FeedSchedule s = schedule(start, "0 0 * * * *");
        List<AudioFileInfo> files = List.of(file("a.mp3"), file("b.mp3"), file("c.mp3"));
        List<RotatedItem> items = service.getCurrentItems(s, files);
        // 2.5 hours ago with hourly cron = 2 or 3 triggers (depending on exact alignment)
        assertTrue(items.size() >= 2 && items.size() <= 3);
        assertEquals("a.mp3", items.get(0).audio().getFileName());
        assertEquals("b.mp3", items.get(1).audio().getFileName());
    }

    @Test
    void capsAtTenItems() {
        // 15 files, start 14.5 hours ago, cron every hour -> ~14-15 triggers, capped at 10
        List<AudioFileInfo> files = IntStream.range(0, 15)
                .mapToObj(i -> file("file" + i + ".mp3")).toList();
        LocalDateTime lastHour = LocalDateTime.now(ZoneOffset.UTC).withMinute(0).withSecond(0).withNano(0);
        Instant start = lastHour.minusHours(14).minusMinutes(30).toInstant(ZoneOffset.UTC);
        FeedSchedule s = schedule(start, "0 0 * * * *");
        List<RotatedItem> items = service.getCurrentItems(s, files);
        assertEquals(10, items.size());
    }

    @Test
    void wrapsCircularly() {
        // 3 files, start 4.5 hours ago, cron every hour -> 4 or 5 triggers
        // File indices wrap: 0,1,2,0,1,...
        List<AudioFileInfo> files = List.of(file("a.mp3"), file("b.mp3"), file("c.mp3"));
        LocalDateTime lastHour = LocalDateTime.now(ZoneOffset.UTC).withMinute(0).withSecond(0).withNano(0);
        Instant start = lastHour.minusHours(4).minusMinutes(30).toInstant(ZoneOffset.UTC);
        FeedSchedule s = schedule(start, "0 0 * * * *");
        List<RotatedItem> items = service.getCurrentItems(s, files);
        assertTrue(items.size() >= 4 && items.size() <= 5);
        // Verify circular wrapping: after c comes a again
        assertEquals("a.mp3", items.get(0).audio().getFileName());
        assertEquals("b.mp3", items.get(1).audio().getFileName());
        assertEquals("c.mp3", items.get(2).audio().getFileName());
        assertEquals("a.mp3", items.get(3).audio().getFileName());
    }

    @Test
    void supportsDailyCron() {
        // Cron: every day at noon. Start 3 days ago at noon exactly.
        // This guarantees exactly 3 triggers have fired (day 0, day 1, day 2)
        // since "now" is not yet at day 3's noon.
        LocalDateTime start = LocalDateTime.now(ZoneOffset.UTC)
                .minusDays(3).withHour(12).withMinute(0).withSecond(0).withNano(0);
        FeedSchedule s = schedule(start.toInstant(ZoneOffset.UTC), "0 0 12 * * *");
        List<AudioFileInfo> files = List.of(file("a.mp3"), file("b.mp3"), file("c.mp3"), file("d.mp3"), file("e.mp3"));
        List<RotatedItem> items = service.getCurrentItems(s, files);
        // Exactly 3 noon triggers: day-3, day-2, day-1 (today's noon hasn't happened or just happened)
        assertTrue(items.size() >= 3 && items.size() <= 4);
        assertEquals("a.mp3", items.get(0).audio().getFileName());
        assertEquals("b.mp3", items.get(1).audio().getFileName());
        assertEquals("c.mp3", items.get(2).audio().getFileName());
    }
}
