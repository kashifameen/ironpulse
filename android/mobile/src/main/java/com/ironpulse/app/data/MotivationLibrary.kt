package com.ironpulse.app.data

import java.time.LocalDate

object MotivationLibrary {

    val dailyQuotes: List<Pair<String, String>> = listOf(
        "The last three or four reps is what makes the muscle grow." to "Arnold Schwarzenegger",
        "Everybody wants to be a bodybuilder, nobody wants to lift no heavy-ass weights." to "Ronnie Coleman",
        "Strength does not come from winning. Your struggles develop your strengths." to "Arnold Schwarzenegger",
        "Start before your excuses get comfortable." to "Discipline First",
        "We are what we repeatedly do. Excellence, then, is not an act, but a habit." to "Aristotle",
        "The only bad workout is the one that didn't happen." to "Consistency Rule",
        "Suffer the pain of discipline or suffer the pain of regret." to "Jim Rohn",
        "Light weight, baby! Step up to the bar and own this set." to "Gym Floor Energy",
        "You don't have to feel motivated — you just have to show up." to "Daily Standard",
        "What seems heavy today will one day be your warm-up." to "Progressive Overload",
        "I hated every minute of training, but I said, 'Don't quit. Suffer now and live the rest of your life as a champion.'" to "Muhammad Ali",
        "If it doesn't challenge you, it doesn't change you." to "Fred DeVito",
        "Rest at the end, not in the middle." to "Kobe Bryant",
        "Beat last week's log by one rep. That's how physiques are built." to "1% Better",
        "Don't count the days — make the days count." to "Muhammad Ali",
        "Discipline equals freedom." to "Jocko Willink",
        "Small sessions beat skipped sessions every single time." to "Momentum",
        "Your future self is watching what you do in the next 45 minutes." to "Long Game",
        "The iron never lies to you. Two hundred pounds is always two hundred pounds." to "Henry Rollins",
        "Sweat first. Doubt later." to "Action Rule",
        "Every hard set leaves a stronger version of you behind." to "Growth",
        "Fall in love with the process and the results will take care of themselves." to "Consistency",
        "Done beats perfect in the gym." to "Execution",
        "Ten minutes into your warm-up, you'll be glad you walked through the door." to "Start Rule",
        "Respect the rest timer. Respect the form. Watch the numbers climb." to "Precision",
        "Win the workout, win the day." to "Daily Momentum",
        "Recovery and sleep are where the muscle actually grows." to "Smart Training",
        "Log every rep. What gets measured gets stronger." to "IronPulse",
        "You are always one workout away from a completely different mood." to "Mental Edge",
        "Don't break the chain — keep your weekly streak alive." to "Streak Power",
        "Heavy work builds more than muscle; it builds unshakable confidence." to "Strength",
        "No shortcuts. Just iron, protein, sleep, and patience." to "Fundamentals",
        "Today's effort is tomorrow's Personal Record." to "Progress",
        "Focus on the set in front of you. Everything else can wait." to "Presence",
        "Take care of your body — it's the only place you have to live." to "Jim Rohn",
        "Action cures anxiety. Pick up the weight." to "Focus",
        "Your comfort zone never hit a PR." to "Challenge",
        "Be stronger than your strongest excuse." to "Mindset",
        "The pain you feel today will be the strength you feel tomorrow." to "Grit",
        "Hard work beats talent when talent doesn't work hard." to "Tim Notke",
        "Control the eccentric, explode the concentric, earn every rep." to "Form Mastery",
        "Champions keep going when they have nothing left in the tank." to "Relentless",
        "One more rep when your mind says stop — that's where growth lives." to "Hypertrophy",
        "Stay patient and trust your numbers. Strength compounds like interest." to "IronPulse Coach",
        "Show up on the days you least want to — those count double." to "Character",
    )

    val restTimerHype: List<String> = listOf(
        "Breathe deep, shake out your arms, visualize your next set.",
        "Lock in your grip & brace your core when the bell rings.",
        "Control the negative — own every inch of the next set!",
        "Hydrate, reset your posture, and beat your previous reps.",
        "Next set is where the magic happens. Stay locked in!",
        "Deep nasal breath in… exhale tension… get ready to lift!",
    )

    val finishWorkoutCheers: List<String> = listOf(
        "Session crushed! Your future self just got stronger.",
        "Another brick laid. Hydrate, get your protein in, and recover hard!",
        "Discipline delivered. Every logged set compounds into real change.",
        "That's how streaks are built. Proud of you for showing up today!",
        "Iron moved, progress locked in. Rest up for the next PR!",
    )

    fun quoteForToday(offset: Int = 0): Pair<String, String> {
        val idx = (LocalDate.now().dayOfYear + offset).mod(dailyQuotes.size)
        return dailyQuotes[idx]
    }

    fun restHypeFor(seed: Int): String =
        restTimerHype[seed.mod(restTimerHype.size)]

    fun randomFinishCheer(): String =
        finishWorkoutCheers[(System.currentTimeMillis() / 1000).toInt().mod(finishWorkoutCheers.size)]
}
