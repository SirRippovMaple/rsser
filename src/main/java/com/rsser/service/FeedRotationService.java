package com.rsser.service;

import com.rsser.model.AudioFileInfo;
import com.rsser.model.FeedSchedule;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

@Service
public class FeedRotationService {

    private static final int MAX_FEED_ITEMS = 10;

    public record RotatedItem(AudioFileInfo audio, Instant pubDate) {}

    /**
     * Given a schedule and the full ordered list of audio files, returns the
     * items that should currently appear in the feed (up to 10), each with
     * its computed publication date.
     *
     * Rotation logic:
     * - The cron expression determines when each successive file is published,
     *   starting from the first cron trigger at or after startDate.
     * - After the last file, it wraps back to the first.
     * - The feed shows the most recent 10 (or fewer if not enough have been published yet).
     */
    public List<RotatedItem> getCurrentItems(FeedSchedule schedule, List<AudioFileInfo> allFiles) {
        if (allFiles.isEmpty()) {
            return List.of();
        }

        Instant now = Instant.now();
        Instant start = schedule.getStartDate();

        if (now.isBefore(start)) {
            return List.of();
        }

        CronExpression cron = CronExpression.parse(schedule.getCron());
        int totalFiles = allFiles.size();
        LinkedList<RotatedItem> window = new LinkedList<>();

        LocalDateTime cursor = LocalDateTime.ofInstant(start, ZoneOffset.UTC);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        int fileIndex = 0;

        // The first trigger at or after start_date
        LocalDateTime trigger = cron.next(cursor.minusNanos(1));

        while (trigger != null && !trigger.isAfter(nowLocal)) {
            Instant pubDate = trigger.toInstant(ZoneOffset.UTC);
            window.addLast(new RotatedItem(allFiles.get(fileIndex % totalFiles), pubDate));
            if (window.size() > MAX_FEED_ITEMS) {
                window.removeFirst();
            }
            fileIndex++;
            trigger = cron.next(trigger);
        }

        return new ArrayList<>(window);
    }

    /**
     * Returns the next cron trigger time after now for the given schedule,
     * or null if there is none (shouldn't happen with standard cron expressions).
     */
    public Instant getNextTrigger(FeedSchedule schedule) {
        CronExpression cron = CronExpression.parse(schedule.getCron());
        LocalDateTime nowLocal = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
        LocalDateTime next = cron.next(nowLocal);
        return next != null ? next.toInstant(ZoneOffset.UTC) : null;
    }
}
