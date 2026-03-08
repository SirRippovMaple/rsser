package com.rsser.service;

import com.rsser.model.AudioFileInfo;
import lombok.extern.slf4j.Slf4j;
import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class AudioMetadataService {

    private static final Map<String, String> MIME_TYPES = Map.of(
            "mp3", "audio/mpeg",
            "m4a", "audio/mp4",
            "m4b", "audio/mp4",
            "ogg", "audio/ogg",
            "flac", "audio/flac",
            "wav", "audio/wav",
            "wma", "audio/x-ms-wma"
    );

    private static final Set<String> SUPPORTED_EXTENSIONS = MIME_TYPES.keySet();

    public boolean isSupportedAudioFile(File file) {
        if (!file.isFile()) return false;
        String name = file.getName().toLowerCase();
        int dot = name.lastIndexOf('.');
        if (dot < 0) return false;
        return SUPPORTED_EXTENSIONS.contains(name.substring(dot + 1));
    }

    public AudioFileInfo readMetadata(File file) {
        String fileName = file.getName();
        String ext = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase();
        String mimeType = MIME_TYPES.getOrDefault(ext, "application/octet-stream");
        long fileSize = file.length();

        String title = stripExtension(fileName);
        String artist = "";
        String album = "";
        long duration = 0;

        try {
            AudioFile audioFile = AudioFileIO.read(file);
            duration = audioFile.getAudioHeader().getTrackLength();

            Tag tag = audioFile.getTag();
            if (tag != null) {
                String t = tag.getFirst(FieldKey.TITLE);
                if (t != null && !t.isBlank()) title = t;
                String a = tag.getFirst(FieldKey.ARTIST);
                if (a != null && !a.isBlank()) artist = a;
                String al = tag.getFirst(FieldKey.ALBUM);
                if (al != null && !al.isBlank()) album = al;
            }
        } catch (Exception e) {
            log.warn("Could not read metadata from {}: {}", fileName, e.getMessage());
        }

        return new AudioFileInfo(fileName, title, artist, album, duration, fileSize, mimeType);
    }

    private String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
