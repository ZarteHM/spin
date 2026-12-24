package com.spin.player;

/**
 * Course du doigt sur le disque (sans Android) : dit combien de musique vaut un angle.
 * Petits gestes : 200° pour 1 s, le vrai 33 tours, pour scratcher ; grands tours d'un seul trait : 100° pour 1 s, pour chercher.
 */
final class Course {
    static final double NEAR = 200, FAR = 100;        // degrés pour 1 s de musique
    static final double SCRATCH = 180, SEEK = 360;    // course où la conversion commence, puis finit de glisser
    /** Retour à partir duquel le sens compte comme changé : en dessous, c'est un tremblement. */
    private static final double TURN = 10;

    /** Angle parcouru (degrés) depuis la pose ou le dernier changement de sens. */
    double angle;
    /** Le sens a changé depuis la pose : c'est un scratch, pas d'élan. */
    boolean turned;
    /** Sens de la course : 1 horaire, -1 à rebours, 0 pas encore connu. */
    int dir;
    private double at, lo, hi;

    /** Le doigt a fait un va-et-vient, même minuscule : ce n'est plus un toucher. */
    boolean rocked;
    /** Aller et retour (dp le long du sillon) à partir desquels c'en est un ; en dessous, le doigt tremble. */
    private static final double ROCK = 3;
    private double arc, arcLo, arcHi;

    void reset() { angle = at = lo = hi = arc = arcLo = arcHi = 0; turned = rocked = false; dir = 0; }

    /** Le doigt a glissé de dp le long du sillon (positif : horaire). */
    void slide(double dp) {
        arc += dp;
        arcLo = Math.min(arcLo, arc);
        arcHi = Math.max(arcHi, arc);
        if (arcHi >= ROCK && arcHi - arc >= ROCK || arcLo <= -ROCK && arc - arcLo >= ROCK) rocked = true;
    }

    /** Le disque tourne de deg degrés (positif : horaire). @return l'avance dans la musique, en secondes */
    double add(double deg) {
        double before = angle;
        at += deg;
        lo = Math.min(lo, at);
        hi = Math.max(hi, at);
        int was = dir;
        if (dir <= 0 && at - lo >= TURN) { dir = 1; hi = at; }
        else if (dir >= 0 && hi - at >= TURN) { dir = -1; lo = at; }
        if (was != 0 && dir != was) turned = true;
        angle = dir > 0 ? at - lo : dir < 0 ? hi - at : Math.max(hi - at, at - lo);
        return deg / perSecond(dir == was ? (before + angle) / 2 : angle);
    }

    /** Degrés pour 1 s de musique, après s degrés de course. */
    static double perSecond(double s) {
        return NEAR + (FAR - NEAR) * Math.max(0, Math.min(1, (s - SCRATCH) / (SEEK - SCRATCH)));
    }
}
