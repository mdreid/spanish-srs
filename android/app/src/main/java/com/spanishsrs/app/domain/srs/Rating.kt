package com.spanishsrs.app.domain.srs

enum class Rating(val value: Int, val label: String) {
    AGAIN(1, "Again"),
    HARD(2, "Hard"),
    GOOD(3, "Good"),
    EASY(4, "Easy");

    companion object {
        fun fromValue(value: Int): Rating =
            entries.firstOrNull { it.value == value } ?: GOOD
    }
}

enum class CardState(val value: Int) {
    NEW(0),
    LEARNING(1),
    REVIEW(2),
    RELEARNING(3);

    companion object {
        fun fromValue(value: Int): CardState =
            entries.firstOrNull { it.value == value } ?: NEW
    }
}
