package com.tallyo.tallyo_backend.config;

import com.tallyo.tallyo_backend.enums.League;
import com.tallyo.tallyo_backend.exception.InvalidRequestException;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** Reads a request's {@code league} param. Spring uses it for every controller. */
@Component
public class LeagueConverter implements Converter<String, League> {

    @Override
    public League convert(String id) {
        return League.fromId(id).orElseThrow(() -> new InvalidRequestException("Invalid league"));
    }
}
