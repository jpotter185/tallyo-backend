package com.tallyo.tallyo_backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;

// deploy.sh relies on this: during a deploy two apps run, and only one may save games.
class SchedulingConfigTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfig.class);

    @Test
    void backgroundJobsRunByDefault() {
        context.run(app -> assertThat(app).hasSingleBean(ScheduledAnnotationBeanPostProcessor.class));
    }

    @Test
    void backgroundJobsCanBeTurnedOff() {
        context.withPropertyValues("tallyo.jobs-enabled=false")
                .run(app -> assertThat(app).doesNotHaveBean(ScheduledAnnotationBeanPostProcessor.class));
    }
}
