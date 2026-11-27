package com.tripscout.ingestion;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs only in the long-lived server process; one-off commands must be able to exit. */
@Configuration
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT2H")
@ConditionalOnWebApplication
@ConditionalOnProperty(name = "tripscout.check.enabled", havingValue = "true")
class NightlyCheck {
    private final SourceCheck check;

    NightlyCheck(SourceCheck check) {
        this.check = check;
    }

    @Bean
    static LockProvider lockProvider(JdbcTemplate jdbc) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder().withJdbcTemplate(jdbc).usingDbTime().build());
    }

    @Scheduled(cron = "${tripscout.check.cron}", zone = "Asia/Kolkata")
    @SchedulerLock(name = "nightly-source-check")
    void run() {
        check.checkAll();
    }
}
