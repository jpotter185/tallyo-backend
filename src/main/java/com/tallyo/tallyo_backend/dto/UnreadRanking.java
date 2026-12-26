package com.tallyo.tallyo_backend.dto;

import java.time.Instant;

/** A started game whose teams' rankings were never read (see GameRepairService.fillMissingRankings). */
public record UnreadRanking(int id, Instant isoDate) {
}
