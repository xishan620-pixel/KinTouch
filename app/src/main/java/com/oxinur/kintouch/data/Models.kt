package com.oxinur.kintouch.data

/**
 * A call-window bucket. Everyone inside it must be called once per [periodDays].
 * Example: "Close family" with periodDays = 60 (2 months), "Cousins" = 90 (3 months).
 *
 * @param anchorEpochDay the day the section was created; cycles are counted from here.
 */
data class Section(
    val id: String,
    val name: String,
    val periodDays: Int,
    val anchorEpochDay: Long,
    val photoPath: String? = null,   // optional cover photo for the cycle
)

/** A relative to keep in touch with. [phone] and [photoPath] are optional. */
data class Person(
    val id: String,
    val name: String,
    val phone: String?,      // null/blank -> the button just marks "called"
    val sectionId: String,
    val photoPath: String? = null,   // absolute path to a saved photo, or null
)

/** One record that you called [personId] on [epochDay]. */
data class CallRecord(
    val personId: String,
    val epochDay: Long,
)

/** App settings. Reminder fires daily at [hour]:[minute]. */
data class Settings(
    val hour: Int = 9,
    val minute: Int = 0,
)

/**
 * The set of people the app decided you should call on [epochDay].
 * [doneIds] tracks who you've already marked called today so the
 * notification can clear itself once everyone is handled.
 */
data class DailyPlan(
    val epochDay: Long,
    val personIds: List<String>,
    val doneIds: Set<String>,
)
