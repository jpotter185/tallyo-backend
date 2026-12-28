package com.tallyo.tallyo_backend.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        return new ConcurrentMapCacheManager("currentContext", "standings");
    }

    @Scheduled(fixedRate = 300000) // 300,000 ms = 5 minutes
    @CacheEvict(value = "currentContext", allEntries = true)
    public void evictCurrentContextCache() {
    }

    // Short, so a finished game's result shows up soon after ESPN posts it. ESPN's own copy
    // can be up to five minutes old. The next request after this fetches the league again, so
    // ESPN isn't called when nobody is looking.
    @Scheduled(fixedRate = 60000) // 60,000 ms = 1 minute
    @CacheEvict(value = "standings", allEntries = true)
    public void evictStandingsCache() {
    }
}
