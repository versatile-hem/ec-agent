package com.ek.app.flipkart.fulfillment.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on Spring scheduling only when an agent is enabled ({@code agent.enabled}, {@code meesho.agent.enabled} or {@code gst.report.enabled} = true).
 * The agent packs real Flipkart orders automatically, so it is off by default.
 */
@Configuration
@EnableScheduling
@ConditionalOnExpression("'${agent.enabled:false}' == 'true' or '${meesho.agent.enabled:false}' == 'true' or '${gst.report.enabled:false}' == 'true'")
public class FulfillmentAgentConfig {
}
