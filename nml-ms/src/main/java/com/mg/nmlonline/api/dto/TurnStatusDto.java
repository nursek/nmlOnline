package com.mg.nmlonline.api.dto;

public record TurnStatusDto(
        int currentTurn,
        boolean autoResolve,
        boolean turnEnded,
        long humansAlive,
        long humansEnded,
        boolean resolving,
        boolean gameFinished) {
}
