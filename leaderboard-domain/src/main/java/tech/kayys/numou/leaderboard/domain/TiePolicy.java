package tech.kayys.numou.leaderboard.domain;
/** Explicit tie semantics; never rely on database row ordering. */
public enum TiePolicy { COMPETITION, DENSE, ORDINAL }
