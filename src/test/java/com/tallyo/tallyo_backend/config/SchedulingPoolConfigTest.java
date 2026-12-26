package com.tallyo.tallyo_backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

// Spring's default scheduler has one thread, so a long job (the NFL injury refresh)
// would delay the 20s live score job. Keep a pool so jobs run side by side.
class SchedulingPoolConfigTest {

    @Test
    void schedulerHasMoreThanOneThread() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties properties = yaml.getObject();

        assertThat(properties).isNotNull();
        assertThat(Integer.parseInt(properties.getProperty("spring.task.scheduling.pool.size")))
                .isGreaterThan(1);
    }
}
