package com.ek.app;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on @Scheduled jobs (monthly GST email, label agent).
 * The label agent stays off unless agent.poll.cron is set.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
