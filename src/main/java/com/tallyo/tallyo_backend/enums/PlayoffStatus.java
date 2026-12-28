package com.tallyo.tallyo_backend.enums;

/**
 * Whether ESPN says a team has made the playoffs or can't anymore. A team without one is still in
 * the race, or its league's standings don't say: MLS only marks which places in the table qualify,
 * and college football marks nothing.
 */
public enum PlayoffStatus {
    CLINCHED,
    ELIMINATED;

    /**
     * From ESPN's words, like "Clinched Wild Card". Its letters can't be used, since x is a
     * division title in baseball and a playoff spot in football.
     *
     * @return null when the words are missing or say neither
     */
    public static PlayoffStatus from(String espnDescription) {
        if (espnDescription == null) {
            return null;
        }
        if (espnDescription.startsWith("Clinched")) {
            return CLINCHED;
        }
        return espnDescription.startsWith("Eliminated") ? ELIMINATED : null;
    }
}
