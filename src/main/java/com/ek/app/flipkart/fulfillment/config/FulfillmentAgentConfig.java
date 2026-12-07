package com.ek.app.flipkart.fulfillment.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on Spring scheduling only when the agent is enabled ({@code agent.enabled=true}).
 * The agent packs real Flipkart orders automatically, so it is off by default.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "agent.enabled", havingValue = "true")
public class FulfillmentAgentConfig {
}
