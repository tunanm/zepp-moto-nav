package dev.zeppmotonav.nav

/** Hình mũi tên trên đồng hồ. [code] cũng là tên file ảnh `turn-<code>.png` trong watch/assets. */
enum class Turn(val code: String, val needsAction: Boolean = true) {
    NONE("none", false),

    /** Có khúc rẽ nhưng không đọc được hướng: vẫn rung, chỉ thiếu mũi tên. */
    UNKNOWN("none"),
    STRAIGHT("s", false),
    LEFT("l"),
    RIGHT("r"),
    SLIGHT_LEFT("sl"),
    SLIGHT_RIGHT("sr"),
    SHARP_LEFT("hl"),
    SHARP_RIGHT("hr"),
    U_LEFT("ul"),
    U_RIGHT("ur"),
    KEEP_LEFT("kl"),
    KEEP_RIGHT("kr"),
    ROUND("o"),
    ROUND_LEFT("ol"),
    ROUND_RIGHT("or"),
    ROUND_STRAIGHT("os"),
    ROUND_U("ou"),
    DESTINATION("d"),
    FERRY("f"),
    ;

    companion object {
        /**
         * Từ hằng số `Maneuver` của Navigation SDK 8.1.0:
         * developers.google.com/.../turnbyturn/model/Maneuver
         */
        fun of(maneuver: Int): Turn = when (maneuver) {
            2, 3, 4 -> DESTINATION
            5, 16, 21, 32, 65 -> STRAIGHT // STRAIGHT, *_UNSPECIFIED, NAME_CHANGE
            6, 22, 33 -> LEFT
            7, 23, 34 -> RIGHT
            10, 26, 37 -> SLIGHT_LEFT
            11, 27, 38 -> SLIGHT_RIGHT
            12, 28, 39 -> SHARP_LEFT
            13, 29, 40 -> SHARP_RIGHT
            14, 30, 41 -> U_RIGHT // quay đầu theo chiều kim đồng hồ
            15, 31, 42 -> U_LEFT
            8, 17, 19, 24, 35 -> KEEP_LEFT
            9, 18, 20, 25, 36 -> KEEP_RIGHT
            43, 44, 61, 62 -> ROUND
            45, 46 -> ROUND_STRAIGHT
            47, 48, 51, 52, 55, 56 -> ROUND_LEFT
            49, 50, 53, 54, 57, 58 -> ROUND_RIGHT
            59, 60 -> ROUND_U
            63, 64 -> FERRY
            else -> NONE // UNKNOWN, DEPART
        }
    }
}
