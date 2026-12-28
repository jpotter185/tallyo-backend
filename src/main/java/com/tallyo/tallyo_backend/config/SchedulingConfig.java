package com.tallyo.tallyo_backend.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on the background jobs (every {@code @Scheduled} method). TALLYO_JOBS_ENABLED=false starts an app that only
 * answers requests: deploy.sh runs one beside the real app, and GameWriter's lock can't stop two apps from saving the
 * same game at once.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "tallyo.jobs-enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
