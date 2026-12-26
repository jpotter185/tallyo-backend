package com.tallyo.tallyo_backend.dto;

import com.tallyo.tallyo_backend.enums.League;

/** A finished game saved before team totals were read (see GameRepairService.fillMissingStatTotals). */
public record UnreadStatTotals(int id, League league) {
}
