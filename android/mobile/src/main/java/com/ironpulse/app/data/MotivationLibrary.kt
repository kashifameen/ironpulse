package com.ironpulse.app.data

import java.time.LocalDate

object MotivationLibrary {

    val dailyQuotes: List<Pair<String, String>> = listOf(
        "Start before your excuses get comfortable." to "Discipline First",
        "Strength is earned one honest rep at a time." to "IronPulse Coach",
        "The only bad workout is the one that didn't happen." to "Consistency Rule",
        "You don't have to feel motivated — you just have to show up." to "Daily Standard",
        "What seems heavy today will one day be your warm-up." to "Progressive Overload",
        "Small sessions beat skipped sessions every single time." to "Momentum",
        "Your future self is watching what you do in the next 45 minutes." to "Long Game",
        "Beat last week's log by one rep. That's how physiques are built." to "1% Better",
        "Discipline sounds a whole lot better than regret." to "Mindset",
        "The bar doesn't care how tired you feel. Show up anyway." to "Grit",
        "Consistency beats intensity when intensity quits in week two." to "Habit Science",
        "Sweat first. Doubt later." to "Action",
        "Every hard set leaves a stronger version of you behind." to "Growth",
        "Build the body that carries your life with energy and confidence." to "Vitality",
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
        "Take care of your body — it's the only place you have to live." to "Health",
        "Action cures anxiety. Pick up the weight." to "Focus",
        "Your comfort zone never hit a PR." to "Challenge",
        "Master the basics and repeat them relentlessly." to "Championship Habits",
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

    fun randomFinishCheer(): String =
        finishWorkoutCheers[(System.currentTimeMillis() / 1000).toInt().mod(finishWorkoutCheers.size)]
}
