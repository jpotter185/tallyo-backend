package com.tallyo.tallyo_backend.dto;

/** The season and week a league is in, going by its stored games. */
public record CurrentWeek(int year, int seasonType, int week) {
}
