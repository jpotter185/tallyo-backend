package com.tallyo.tallyo_backend.dto;

import com.tallyo.tallyo_backend.enums.GameState;

import java.time.Instant;

/** What the refresh jobs check on a stored game before they save over it. */
public record StoredGame(int id, GameState gameState, Boolean finalGame, Instant finalSince, String spreadText,
                         boolean hasStats) {
}
