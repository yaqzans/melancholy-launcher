package nickrout.lenslauncher.util

/**
 * Which settings do something right now (docs/RULES.md: no setting that does nothing). Pure, so every combination is
 * tested. A setting that would have no effect is not shown; searching for it leads to the one that brings it back.
 */
object SettingsRules {

    data class State(
        val clock: Boolean, val subtitle: Int, val homeStyle: Int, val focusPicks: Boolean, val freeMode: Boolean,
        val sortByName: Boolean, val letters: Boolean, val rings: Boolean, val joystick: Boolean, val pad: Boolean,
        val magnet: Boolean, val split: Boolean, val lightPage: Boolean, val suggestions: Boolean,
        val focusBreaks: Int, val thumbReach: Boolean, val dots: Boolean = false,
        val flick: Boolean = false,
    )

    enum class Row {
        CLOCK_SUBTITLE, WEATHER, SECOND_ZONE, FOCUS_ROW, FOCUS_ROW_PICK, LAST_ROW, FREE_ARRANGE, LETTERS, LETTER_LOOK,
        RING_SOURCE, RING_STYLE, SUGGESTIONS_LEARNED, JOYSTICK_LOOK, MAGNET_STRENGTH, PAD_LOOK, PAD_HAPTICS, SPLIT_LINE,
        LEFT_HANDED, BACKGROUND, TRY_WALLPAPER, LIGHT_PAGE_NOTE, BREAK_LENGTH, JOYSTICK_AIM, MORE_BAR, PEEK, FLICK_APPS,
    }

    @JvmStatic
    fun applies(row: Row, s: State): Boolean = when (row) {
        Row.CLOCK_SUBTITLE, Row.WEATHER -> s.clock                       // both are drawn inside the clock
        Row.SECOND_ZONE -> s.clock && s.subtitle == 3
        Row.FOCUS_ROW -> s.homeStyle == 3
        Row.FOCUS_ROW_PICK -> s.homeStyle == 3 && s.focusPicks
        Row.LAST_ROW, Row.LETTERS -> !s.freeMode && (row != Row.LETTERS || s.sortByName)
        Row.LETTER_LOOK -> s.letters && !s.freeMode && s.sortByName
        Row.FREE_ARRANGE -> s.freeMode
        Row.RING_SOURCE -> s.rings || (s.thumbReach && !s.freeMode) // thumb reach puts your most used apps nearest, counted this way
        Row.RING_STYLE -> s.rings
        Row.SUGGESTIONS_LEARNED -> s.suggestions
        Row.JOYSTICK_LOOK, Row.JOYSTICK_AIM -> s.joystick
        Row.MORE_BAR -> s.joystick || s.pad || s.split                   // all there is under More belongs to one of them
        Row.MAGNET_STRENGTH -> s.joystick && s.magnet
        Row.PAD_LOOK, Row.PAD_HAPTICS -> s.pad
        Row.SPLIT_LINE -> s.split
        Row.LEFT_HANDED -> s.joystick || s.pad || s.split || (s.thumbReach && !s.freeMode) // also which side thumb reach and the middle line favour
        Row.BACKGROUND, Row.TRY_WALLPAPER -> !s.lightPage                // light mode paints its own page over both
        Row.LIGHT_PAGE_NOTE -> s.lightPage
        Row.BREAK_LENGTH -> s.focusBreaks != 0
        Row.FLICK_APPS -> s.joystick && s.flick
        Row.PEEK -> s.dots                                               // the dot is what says there is something to read
    }

    /** Home layouts that differ from each other: without the clock, Editorial is exactly Classic. */
    @JvmStatic
    fun homeStyles(clock: Boolean): IntArray = if (clock) intArrayOf(0, 1, 2, 3) else intArrayOf(0, 1, 3)

    // letters: the pointing line needs the free corner, and between apps every letter has its line already and is one
    // size, so Big would be the same as Bold
    @JvmStatic
    fun letterStyles(place: Int): IntArray = when (place) {
        0 -> intArrayOf(0, 1, 2, 3, 4)
        3 -> intArrayOf(0, 1, 3)
        else -> intArrayOf(0, 1, 2, 3)
    }

    /** The letter style in use: the one chosen, or the nearest one that exists in this place. */
    @JvmStatic
    fun letterStyle(place: Int, chosen: Int): Int =
        if (chosen in letterStyles(place)) chosen else if (chosen == 2) 1 else 0
}
