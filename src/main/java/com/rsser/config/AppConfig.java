package com.rsser.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "rsser")
public class AppConfig {

    private String rootFolder;
    private String baseUrl;
}
