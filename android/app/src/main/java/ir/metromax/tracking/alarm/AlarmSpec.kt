package ir.metromax.tracking.alarm

import ir.metromax.engine.TransferInstruction

/** Why an alarm rings. The screen and the questions afterwards follow it. */
enum class AlarmKind {
    /** At the trip's destination. */
    DESTINATION,

    /** At the trip's line change: which line and platform to take. */
    TRANSFER,

    /** The person rode off the planned way (wrong train or wrong direction). */
    WRONG_WAY,
}

/** When to ask "plan the way again from here?" once the alarm is stopped. */
enum class AskReroute { NEVER, IF_PASSED, ALWAYS }

/**
 * Everything one alarm is, in one place (docs/proposals/alarm-scenarios.md). Built only by [AlarmSpecs];
 * played by DestinationAlarm, followed by [AlarmSession], answered by AlarmAnswers. Sound, vibration, voice
 * and loudness are not here: they are the user's alarm settings at the moment it rings.
 */
data class AlarmSpec(
    val kind: AlarmKind,
    /** The station it rang at. */
    val stationId: Int,
    /** The trip's destination (what "plan again" plans to). */
    val destinationId: Int,
    /** Stopping it needs the alertness question. */
    val quiz: Boolean,
    /** Stations the train stops at while nobody answers are counted (the person may be asleep). */
    val countStops: Boolean,
    val askReroute: AskReroute,
    /** Arriving at one of these stops the alarm by itself: the person is (back) on the right way. */
    val backOnRoute: Set<Int> = emptySet(),
    /** Stopping it (with nobody passed) ends the trip. */
    val endsTripOnStop: Boolean = false,
    /** What the screen and the notification say. */
    val title: String = "",
    val text: String = "",
    /** At a line change: the line to board and which way, for the screen. */
    val change: TransferInstruction? = null,
    val walkTo: Int? = null,
    val nextTerminal: Int? = null,
)

/** The only place that decides what each kind of alarm does (the table in alarm-scenarios.md). */
object AlarmSpecs {
    fun destination(destinationId: Int, quiz: Boolean, title: String, text: String) = AlarmSpec(
        kind = AlarmKind.DESTINATION,
        stationId = destinationId,
        destinationId = destinationId,
        quiz = quiz,
        countStops = true,
        askReroute = AskReroute.IF_PASSED,
        endsTripOnStop = true,
        title = title,
        text = text,
    )

    /** [ahead]: the stations of the plan after the line change - reaching one of them means the right train. */
    fun transfer(
        stationId: Int,
        destinationId: Int,
        ahead: Set<Int>,
        quiz: Boolean,
        title: String,
        text: String,
        change: TransferInstruction? = null,
    ) = AlarmSpec(
        kind = AlarmKind.TRANSFER,
        stationId = stationId,
        destinationId = destinationId,
        quiz = quiz,
        countStops = true,
        askReroute = AskReroute.IF_PASSED,
        backOnRoute = ahead - stationId,
        title = title,
        text = text,
        change = change,
    )

    /**
     * [wayBack]: the stations of the way from here to the destination - reaching one of them means the person
     * turned round by themselves. Never the alertness question: whoever rides the wrong way is awake.
     */
    fun wrongWay(
        stationId: Int,
        destinationId: Int,
        wayBack: Set<Int>,
        title: String,
        text: String
    ) = AlarmSpec(
        kind = AlarmKind.WRONG_WAY,
        stationId = stationId,
        destinationId = destinationId,
        quiz = false,
        countStops = true,
        askReroute = AskReroute.ALWAYS,
        backOnRoute = wayBack - stationId,
        title = title,
        text = text,
    )
}
