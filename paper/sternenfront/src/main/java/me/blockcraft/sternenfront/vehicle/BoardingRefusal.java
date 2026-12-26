package me.blockcraft.sternenfront.vehicle;

import java.util.Optional;

/** Why a fighter on the field may not board the speeder they clicked. */
enum BoardingRefusal {
    ENEMY("speeder.enemy"), OCCUPIED("speeder.occupied");

    final String message;

    BoardingRefusal(String message) {
        this.message = message;
    }

    static Optional<BoardingRefusal> of(boolean ownSide, boolean occupied) {
        return !ownSide ? Optional.of(ENEMY) : occupied ? Optional.of(OCCUPIED) : Optional.empty();
    }
}
