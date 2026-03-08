package com.rsser.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
public class FeedSchedule {

    private String title;
    private String description;
    private String author;
    private String language;
    @JsonProperty("image_url")
    private String imageUrl;

    @JsonProperty("start_date")
    private Instant startDate;

    private String cron;

    @JsonProperty("file_order")
    private List<String> fileOrder;
}
