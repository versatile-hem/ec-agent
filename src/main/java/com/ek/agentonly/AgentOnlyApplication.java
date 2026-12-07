package com.ek.agentonly;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.quartz.QuartzAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * Database-free entry point that runs ONLY the Flipkart fulfilment agent (pack -&gt; label -&gt; print -&gt;
 * ready-to-dispatch). No Postgres, no web server, no REST API.
 * <p>
 * It lives outside {@code com.ek.app} on purpose so the normal application's component scan never picks it up.
 * Start it with:
 * <pre>
 * java -Dloader.main=com.ek.agentonly.AgentOnlyApplication -cp ec-agent.jar \
 *      org.springframework.boot.loader.launch.PropertiesLauncher --agent.interval=30m --agent.orders=1
 * </pre>
 */
@Configuration
@EnableAutoConfiguration(exclude = {
        DataSourceAutoConfiguration.class,
        DataSourceTransactionManagerAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class,
        JpaRepositoriesAutoConfiguration.class,
        QuartzAutoConfiguration.class })
@ComponentScan(basePackages = {
        "com.ek.app.flipkart", "com.ek.app.meesho",
        "com.ek.app.scheduler",
        "com.ek.app.service" })
public class AgentOnlyApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(AgentOnlyApplication.class);
        app.setAdditionalProfiles("agentonly");
        // No web server: the agent is a background scheduler only.
        app.setDefaultProperties(java.util.Map.of("spring.main.web-application-type", "none"));
        // This entry point exists to run the agent, so switch it on. System properties outrank
        // application.properties (which defaults agent.enabled to false); an explicit
        // --agent.enabled=false on the command line still wins.
        System.setProperty("agent.enabled", "true");
        app.run(args);
    }
}
