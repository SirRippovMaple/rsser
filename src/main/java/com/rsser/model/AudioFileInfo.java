package com.rsser.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class AudioFileInfo {

    private final String fileName;
    private final String title;
    private final String artist;
    private final String album;
    private final long durationSeconds;
    private final long fileSizeBytes;
    private final String mimeType;
}
