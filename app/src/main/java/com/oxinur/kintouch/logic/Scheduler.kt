package com.oxinur.kintouch.logic

import com.oxinur.kintouch.data.CallRecord
import com.oxinur.kintouch.data.Person
import com.oxinur.kintouch.data.Section
import kotlin.random.Random

/**
 * Decides who to call today. Pure functions only (no Android, no storage) so the
 * rules are easy to read and test.
 *
 * The rules, in plain words:
 *  - Each section repeats in cycles of `periodDays`. Inside a cycle every member
 *    must be called once. When all are done the section rests until the cycle
 *    ends, then everyone becomes due again.
 *  - Normally we suggest ONE person/day: the most urgent, with random tie-breaks.
 *  - A feasibility check makes sure 1/day can still beat every deadline. If it
 *    can't, today's count rises to 2 or 3.
 *  - Extra (2nd/3rd) people are also sprinkled in randomly *before* crunch time,
 *    so the busy days are scattered across the window instead of piling up at the end.
 */
object Scheduler {

    /** A person who still needs a call in their section's current cycle. */
    data class Due(
        val person: Person,
        /** Days from today until this person's cycle deadline (0 = due today). */
        val daysLeft: Long,
    )

    /** Hard cap on how many people we'll ever ask you to call in one day. */
    const val MAX_PER_DAY = 3

    /**
     * Everyone currently due, i.e. not yet called within their section's
     * current cycle. Sorted by urgency (soonest deadline first).
     */
    fun dueList(
        people: List<Person>,
        sections: List<Section>,
        calls: List<CallRecord>,
        today: Long,
    ): List<Due> {
        val byId = sections.associateBy { it.id }
        val result = ArrayList<Due>()
        for (p in people) {
            val section = byId[p.sectionId] ?: continue
            val (cycleStart, cycleEnd) = currentCycle(section, today)
            val calledThisCycle = calls.any { it.personId == p.id && it.epochDay >= cycleStart }
            if (!calledThisCycle) {
                result.add(Due(p, daysLeft = cycleEnd - today))
            }
        }
        return result.sortedBy { it.daysLeft }
    }

    /** [start, end] epoch-day bounds of the section's cycle that contains [today]. */
    fun currentCycle(section: Section, today: Long): Pair<Long, Long> {
        val period = section.periodDays.coerceAtLeast(1)
        val elapsed = (today - section.anchorEpochDay).coerceAtLeast(0)
        val index = elapsed / period
        val start = section.anchorEpochDay + index * period
        val end = start + period - 1
        return start to end
    }

    /**
     * Minimum number we MUST call today so that 1/day from here on still beats
     * every deadline. Classic earliest-deadline feasibility:
     * by the k-th person's deadline we need k people done; if the days available
     * are fewer than k we must front-load the difference.
     */
    fun minimumToday(due: List<Due>): Int {
        if (due.isEmpty()) return 0
        var minToday = 1
        due.forEachIndexed { i, d ->
            val k = i + 1                    // need k people done by this deadline
            val daysAvailable = d.daysLeft + 1   // today counts as a usable day
            val mustDoNow = (k - daysAvailable + 1).toInt()
            if (mustDoNow > minToday) minToday = mustDoNow
        }
        return minToday.coerceIn(1, MAX_PER_DAY)
    }

    /**
     * How many people to call today. Starts from the feasibility floor, then —
     * if the overall load is tight — randomly adds extra people so the heavy
     * days land at random points in the window, not all at the deadline.
     */
    fun countForToday(due: List<Due>, rng: Random = Random.Default): Int {
        if (due.isEmpty()) return 0
        var count = minimumToday(due)

        val p = due.size
        // Horizon = days available until the LAST deadline (today inclusive).
        val horizon = (due.maxOf { it.daysLeft } + 1).coerceAtLeast(1)
        // If there are more people than days, we need this fraction of extra
        // calls per day on average. Use it as a per-day probability to scatter them.
        val extraProb = ((p - horizon).toDouble() / horizon).coerceIn(0.0, 1.0)

        while (count < MAX_PER_DAY && count < p && rng.nextDouble() < extraProb) {
            count++
        }
        return count.coerceAtMost(p)
    }

    /**
     * The actual people to call today. The most-urgent `minimumToday` are locked
     * in (so the nearest deadline is never neglected); any remaining slots are
     * filled at random from the rest — that's the "select randomly" behaviour.
     */
    fun pickForToday(due: List<Due>, rng: Random = Random.Default): List<Person> {
        if (due.isEmpty()) return emptyList()
        val count = countForToday(due, rng)
        val locked = minimumToday(due).coerceAtMost(count)

        val mustInclude = due.take(locked).map { it.person }
        val pool = due.drop(locked).map { it.person }.shuffled(rng)
        val fill = pool.take(count - locked)
        return (mustInclude + fill)
    }
}
