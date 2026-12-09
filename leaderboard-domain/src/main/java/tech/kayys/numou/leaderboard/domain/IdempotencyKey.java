package tech.kayys.numou.leaderboard.domain;
import java.util.Objects;
public record IdempotencyKey(String value) { public IdempotencyKey{Objects.requireNonNull(value); value=value.trim(); if(value.isEmpty()||value.length()>200)throw new IllegalArgumentException("key must contain 1..200 characters");} }
