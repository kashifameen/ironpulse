package com.ironpulse.app.data

import java.time.LocalDate

object MotivationLibrary {

    val dailyQuotes: List<Pair<String, String>> = listOf(
        "The strong believer is better and more beloved to Allah than the weak believer, while there is good in both. Strive for what benefits you and seek Allah's help." to "Prophet Muhammad (ﷺ) • Sahih Muslim 2664",
        "The most beloved deeds to Allah are those that are most consistent, even if they are small." to "Prophet Muhammad (ﷺ) • Sahih al-Bukhari 6464",
        "For indeed, with hardship comes ease. Indeed, with hardship comes ease." to "Quran • Surah Ash-Sharh (94:5–6)",
        "Your body is an Amanah — a trust from Allah. Train it with discipline, nourish it with Halal food, and honour its strength." to "Amanah Mindset",
        "Say Bismillah before you grip the bar — turn every rep into an act of discipline, gratitude, and purpose." to "Niyyah & Iron",
        "And that man shall have nothing except what he strives for." to "Quran • Surah An-Najm (53:39)",
        "Tie your camel first, then put your trust in Allah. Log every set, hit your protein, sleep well, and leave the results to Him." to "Prophet Muhammad (ﷺ) • Tirmidhi 2517",
        "Indeed, Allah will not change the condition of a people until they change what is in themselves." to "Quran • Surah Ar-Ra'd (13:11)",
        "Your body has a right over you — give it movement, strength, clean fuel, and deep rest." to "Prophet Muhammad (ﷺ) • Sahih al-Bukhari 1975",
        "Two blessings many people lose sight of: good health and free time. Don't waste either today." to "Prophet Muhammad (ﷺ) • Sahih al-Bukhari 6412",
        "Allah does not burden a soul beyond that which it can bear. You have more strength inside you than your mind admits." to "Quran • Surah Al-Baqarah (2:286)",
        "Seek help through patience and prayer. Indeed, Allah is with the patient." to "Quran • Surah Al-Baqarah (2:153)",
        "If you are grateful, I will surely increase you in favour. Say Alhamdulillah for strong legs and working lungs." to "Quran • Surah Ibrahim (14:7)",
        "So do not weaken and do not grieve — rise with Sabr and honour every rep." to "Quran • Surah Aal-Imran (3:139)",
        "And those who strive for Us — We will surely guide them to Our ways." to "Quran • Surah Al-Ankabut (29:69)",
        "Patience is of two kinds: patience over what pains you, and patience against what tempts you." to "Ali ibn Abi Talib (RA)",
        "Teach your children swimming, archery, and horsemanship — build physical strength with noble purpose." to "Umar ibn al-Khattab (RA)",
        "Barakah lives in early mornings and steady discipline — show up even when your nafs begs for comfort." to "Fajr Discipline",
        "Master your nafs under the heavy iron, and you will master it everywhere else in life." to "Conquer the Nafs",
        "Train with Ihsaan (excellence) — crisp form, full range of motion, and zero shortcuts even when nobody is watching." to "Ihsaan in Action",
        "Sabr is not waiting passively — it is holding steady through the burn until the final clean rep is locked out." to "Sabr & Grit",
        "Istiqamah beats bursts of motivation. Four disciplined workouts every week will transform you, InshaAllah." to "Istiqamah",
        "Actions are judged by intentions — train with niyyah to stay strong for your deen, your family, and those who rely on you." to "Prophet Muhammad (ﷺ) • Sahih al-Bukhari 1",
        "Eat from whatever is Halal and Tayyib — pure, wholesome high-protein food honours the work you put into the gym." to "Quran • Surah Al-Baqarah (2:168)",
        "I hated every minute of training, but I said, 'Don't quit. Suffer now and live the rest of your life as a champion.'" to "Muhammad Ali",
        "Don't count the days — make the days count, and thank Allah for every chance to improve." to "Muhammad Ali",
        "Alhamdulillah — stay humble in victory, stay hungry in training, and never skip the hard rounds." to "Khabib Nurmagomedov",
        "Discipline your nafs with strong habits, or it will busy you with weakness and excuses." to "Classical Wisdom • Imam Al-Shafi'i",
        "What feels heavy today will one day be your warm-up, Bi'idhnillah. Stay patient and add one more rep." to "Progressive Overload",
        "Alhamdulillah for the energy to walk through the gym doors today — many people pray for the health you have right now." to "Shukr & Strength",
        "Strength without humility is empty; humility paired with strength is unstoppable." to "Adab & Power",
        "When the last three reps burn, remember: ease always follows hardship. Breathe, brace, and finish strong." to "Ease After Hardship",
        "Every drop of sweat spent protecting your health with sincere intention carries barakah." to "Sincere Niyyah",
        "Don't let laziness steal the strength Allah placed within your reach — stand up, say Bismillah, and claim set one." to "Action Over Excuses",
        "Make your body strong enough to stand long in prayer and carry life's responsibilities with ease." to "Strong Believer",
        "A grateful heart lifts heavier than an anxious mind. Say Alhamdulillah and step up to the bar." to "Gratitude First",
        "Small, consistent sessions repeated all year build mountains — that is the Sunnah of lasting change." to "Daily Sunnah",
        "Rest is part of the balance Allah built into creation. Train hard, eat Halal protein, sleep deeply, wake renewed." to "Mizan & Recovery",
        "Protect your focus on the gym floor. Silence distractions and give every set your full presence." to "Presence & Focus",
        "Comfort never built character or muscle. Step outside your comfort zone with Sabr and watch yourself grow." to "Growth Mindset",
        "Never belittle a 30-minute workout — consistency in small good deeds is beloved to Allah." to "Keep the Streak",
        "Log every lift, respect your rest timer, and trust the steady barakah Allah puts in honest effort." to "IronPulse Coach",
        "When motivation fades, let discipline, gratitude, and faith carry you through the workout." to "Unshakable Standard",
        "Don't compare your chapter one to someone else's chapter ten — beat yesterday's self with Shukr." to "Humble Progress",
        "One more clean rep when your nafs whispers quit — that is where real strength is forged." to "Mental Toughness",
        "Start before your excuses get comfortable. Say Bismillah and move the weight." to "Discipline First",
        "Take care of your body today so you can serve your family and your purpose for decades to come, InshaAllah." to "Legacy of Health",
        "No shortcuts — just Bismillah, heavy iron, Halal protein, solid sleep, and Sabr." to "The Fundamentals",
        "Your future self is watching what you do in the next 45 minutes. Make it count with Ihsaan." to "Long Game",
        "Show up on the days you least feel like it — those are the sessions that forge real iman and grit." to "Character",
    )

    val restTimerHype: List<String> = listOf(
        "Deep breath, say Bismillah, brace your core — own this next set!",
        "Sabr & focus: your body is an Amanah, honour it with crisp form.",
        "Alhamdulillah for the strength to push — beat your last rep count!",
        "Lock in your grip, control the negative, train with Ihsaan.",
        "With hardship comes ease — breathe deep and dominate the next set!",
        "Hydrate, reset your posture, clear your mind, and conquer your nafs.",
        "Every clean rep is an investment in a stronger believer. Ready up!",
        "Deep breath in… Tawakkul in your heart… step up and lift strong!",
    )

    val finishWorkoutCheers: List<String> = listOf(
        "Alhamdulillah — session crushed! Fuel up with Halal protein and recover well.",
        "MashaAllah! Consistent effort brings barakah in strength, energy, and health.",
        "Amanah honoured today! Hydrate, eat Tayyib food, and rest up for the next PR.",
        "Allahumma barik — another disciplined brick laid. Keep the Istiqamah alive!",
        "Alhamdulillah for strong health and another finished session. Proud of your grit!",
        "Sabr delivered, iron moved, progress logged. May Allah put barakah in your gains!",
        "MashaAllah! You beat your excuses today — now recover like a champion.",
        "Stronger than yesterday, Bi'idhnillah! Log your meal and enjoy the rest.",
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
