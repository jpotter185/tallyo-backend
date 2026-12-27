package com.tallyo.tallyo_backend.dto;

import com.tallyo.tallyo_backend.enums.League;

import java.time.Instant;

/** A finished game whose stored result still has to be checked against ESPN's (see GameRepairService.confirmFinalGames). */
public record UnconfirmedFinal(int id, League league, Instant isoDate) {
}
