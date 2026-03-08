package com.rsser.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rsser.config.AppConfig;
import com.rsser.model.AudioFileInfo;
import com.rsser.model.FeedSchedule;
import com.rsser.service.AudioMetadataService;
import com.rsser.service.FeedRotationService;
import com.rsser.service.FeedRotationService.RotatedItem;
import com.rometools.modules.itunes.EntryInformation;
import com.rometools.modules.itunes.EntryInformationImpl;
import com.rometools.modules.itunes.FeedInformation;
import com.rometools.modules.itunes.FeedInformationImpl;
import com.rometools.modules.itunes.types.Duration;
import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndContentImpl;
import com.rometools.rome.feed.synd.SyndEnclosure;
import com.rometools.rome.feed.synd.SyndEnclosureImpl;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndEntryImpl;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.feed.synd.SyndFeedImpl;
import com.rometools.rome.io.SyndFeedOutput;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@RestController
@RequiredArgsConstructor
public class FeedController {

    private static final String SCHEDULE_FILE = "schedule.json";

    private final AppConfig appConfig;
    private final AudioMetadataService audioMetadataService;
    private final FeedRotationService feedRotationService;
    private final ObjectMapper objectMapper;

    @GetMapping("/")
    public ResponseEntity<String> listFeeds() {
        File root = new File(appConfig.getRootFolder());
        if (!root.isDirectory()) {
            return ResponseEntity.ok("No feeds found. Root folder does not exist.");
        }

        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs == null || dirs.length == 0) {
            return ResponseEntity.ok("No feeds found.");
        }

        StringBuilder html = new StringBuilder();
        html.append("<html><body><h1>Available Feeds</h1><ul>");
        for (File dir : dirs) {
            File scheduleFile = new File(dir, SCHEDULE_FILE);
            if (scheduleFile.exists()) {
                String name = dir.getName();
                String encodedName = URLEncoder.encode(name, StandardCharsets.UTF_8);
                html.append("<li><a href=\"/feed/").append(encodedName).append("\">")
                        .append(name).append("</a></li>");
            }
        }
        html.append("</ul></body></html>");
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html.toString());
    }

    @GetMapping(value = "/feed/{feedName}", produces = "application/rss+xml;charset=UTF-8")
    public ResponseEntity<String> getFeed(@PathVariable String feedName) {
        File feedDir = resolveFeedDir(feedName);
        FeedSchedule schedule = loadSchedule(feedDir);
        List<AudioFileInfo> allFiles = loadAudioFiles(feedDir, schedule);
        List<RotatedItem> currentItems = feedRotationService.getCurrentItems(schedule, allFiles);

        try {
            SyndFeed feed = new SyndFeedImpl();
            feed.setFeedType("rss_2.0");
            feed.setTitle(schedule.getTitle() != null ? schedule.getTitle() : feedName);
            feed.setDescription(schedule.getDescription() != null ? schedule.getDescription() : "Audio feed: " + feedName);
            feed.setLink(appConfig.getBaseUrl() + "/feed/" + URLEncoder.encode(feedName, StandardCharsets.UTF_8));
            if (schedule.getLanguage() != null) {
                feed.setLanguage(schedule.getLanguage());
            }

            FeedInformation feedItunes = new FeedInformationImpl();
            if (schedule.getAuthor() != null) {
                feedItunes.setAuthor(schedule.getAuthor());
            }
            if (schedule.getImageUrl() != null) {
                try {
                    feedItunes.setImage(new java.net.URL(schedule.getImageUrl()));
                } catch (Exception ignored) {}
            }
            feed.getModules().add(feedItunes);

            List<SyndEntry> entries = new ArrayList<>();
            for (RotatedItem item : currentItems) {
                SyndEntry entry = new SyndEntryImpl();
                entry.setTitle(item.audio().getTitle());
                entry.setPublishedDate(Date.from(item.pubDate()));

                SyndContent description = new SyndContentImpl();
                StringBuilder desc = new StringBuilder();
                if (!item.audio().getArtist().isEmpty()) desc.append("Artist: ").append(item.audio().getArtist());
                if (!item.audio().getAlbum().isEmpty()) {
                    if (!desc.isEmpty()) desc.append(" | ");
                    desc.append("Album: ").append(item.audio().getAlbum());
                }
                description.setValue(desc.toString());
                entry.setDescription(description);

                String fileUrl = appConfig.getBaseUrl() + "/audio/" +
                        URLEncoder.encode(feedName, StandardCharsets.UTF_8) + "/" +
                        URLEncoder.encode(item.audio().getFileName(), StandardCharsets.UTF_8);
                entry.setLink(fileUrl);

                SyndEnclosure enclosure = new SyndEnclosureImpl();
                enclosure.setUrl(fileUrl);
                enclosure.setType(item.audio().getMimeType());
                enclosure.setLength(item.audio().getFileSizeBytes());
                entry.setEnclosures(List.of(enclosure));

                EntryInformation entryItunes = new EntryInformationImpl();
                if (item.audio().getDurationSeconds() > 0) {
                    entryItunes.setDuration(new Duration(item.audio().getDurationSeconds()));
                }
                if (!item.audio().getArtist().isEmpty()) {
                    entryItunes.setAuthor(item.audio().getArtist());
                }
                entry.getModules().add(entryItunes);

                entries.add(entry);
            }

            Collections.reverse(entries);
            feed.setEntries(entries);

            SyndFeedOutput output = new SyndFeedOutput();
            String xml = output.outputString(feed);

            ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                    .contentType(MediaType.valueOf("application/rss+xml;charset=UTF-8"));

            Instant nextTrigger = feedRotationService.getNextTrigger(schedule);
            if (nextTrigger != null) {
                long maxAge = java.time.Duration.between(Instant.now(), nextTrigger).getSeconds();
                if (maxAge > 0) {
                    response.header(HttpHeaders.CACHE_CONTROL, "public, max-age=" + maxAge);
                    response.header(HttpHeaders.EXPIRES, DateTimeFormatter.RFC_1123_DATE_TIME
                            .format(ZonedDateTime.ofInstant(nextTrigger, ZoneOffset.UTC)));
                }
            }

            return response.body(xml);
        } catch (Exception e) {
            log.error("Error generating feed for {}", feedName, e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error generating feed");
        }
    }

    @GetMapping("/audio/{feedName}/{fileName}")
    public ResponseEntity<Resource> getAudio(@PathVariable String feedName, @PathVariable String fileName) {
        File feedDir = resolveFeedDir(feedName);
        File audioFile = new File(feedDir, fileName);

        if (!audioFile.exists() || !audioFile.isFile()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Audio file not found");
        }

        // Prevent path traversal
        if (!audioFile.toPath().normalize().startsWith(feedDir.toPath().normalize())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }

        String ext = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase();
        String contentType = switch (ext) {
            case "mp3" -> "audio/mpeg";
            case "m4a", "m4b" -> "audio/mp4";
            case "ogg" -> "audio/ogg";
            case "flac" -> "audio/flac";
            case "wav" -> "audio/wav";
            default -> "application/octet-stream";
        };

        FileSystemResource resource = new FileSystemResource(audioFile);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=604800")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + fileName + "\"")
                .contentLength(audioFile.length())
                .body(resource);
    }

    private File resolveFeedDir(String feedName) {
        Path root = Path.of(appConfig.getRootFolder()).normalize();
        Path feedPath = root.resolve(feedName).normalize();

        // Prevent path traversal
        if (!feedPath.startsWith(root)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }

        File feedDir = feedPath.toFile();
        if (!feedDir.isDirectory()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Feed not found: " + feedName);
        }
        return feedDir;
    }

    private FeedSchedule loadSchedule(File feedDir) {
        File scheduleFile = new File(feedDir, SCHEDULE_FILE);
        if (!scheduleFile.exists()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No schedule.json in feed folder");
        }
        try {
            return objectMapper.readValue(scheduleFile, FeedSchedule.class);
        } catch (Exception e) {
            log.error("Error reading schedule from {}", feedDir, e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Invalid schedule.json");
        }
    }

    private List<AudioFileInfo> loadAudioFiles(File feedDir, FeedSchedule schedule) {
        if (schedule.getFileOrder() != null && !schedule.getFileOrder().isEmpty()) {
            List<AudioFileInfo> ordered = new ArrayList<>();
            for (String name : schedule.getFileOrder()) {
                File f = new File(feedDir, name);
                if (f.exists() && audioMetadataService.isSupportedAudioFile(f)) {
                    ordered.add(audioMetadataService.readMetadata(f));
                } else {
                    log.warn("File listed in schedule not found or unsupported: {}", name);
                }
            }
            return ordered;
        }

        File[] files = feedDir.listFiles(f -> audioMetadataService.isSupportedAudioFile(f));
        if (files == null || files.length == 0) {
            return List.of();
        }
        Arrays.sort(files, Comparator.comparing(File::getName));
        return Arrays.stream(files).map(audioMetadataService::readMetadata).toList();
    }
}
