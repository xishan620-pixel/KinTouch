package com.oxinur.kintouch.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/**
 * Single source of truth for all app data. Persists everything as JSON inside
 * one SharedPreferences file, so there are no extra database dependencies to set up.
 *
 * Access it everywhere via [Repository.get].
 */
class Repository private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("kintouch", Context.MODE_PRIVATE)

    // ---- In-memory caches (loaded once, kept in sync on every save) ----
    var sections: List<Section> = loadSections(); private set
    var people: List<Person> = loadPeople(); private set
    var calls: List<CallRecord> = loadCalls(); private set
    var settings: Settings = loadSettings(); private set

    // Compose-observable plan: any composable reading this auto-recomposes when it changes.
    var currentPlan: DailyPlan? by mutableStateOf(dailyPlan()); private set

    // ---------------------------------------------------------------- Sections
    fun addSection(name: String, periodDays: Int, photoPath: String? = null) {
        val s = Section(UUID.randomUUID().toString(), name.trim(), periodDays, today(), photoPath)
        sections = sections + s
        saveSections()
    }

    /** Edit a time cycle's name, period and photo. The cycle anchor stays the same. */
    fun updateSection(id: String, name: String, periodDays: Int, photoPath: String?) {
        val existing = sections.firstOrNull { it.id == id } ?: return
        if (existing.photoPath != photoPath) ImageStore.delete(existing.photoPath)
        sections = sections.map {
            if (it.id == id) it.copy(name = name.trim(), periodDays = periodDays, photoPath = photoPath) else it
        }
        saveSections()
    }

    fun deleteSection(id: String) {
        sections.firstOrNull { it.id == id }?.let { ImageStore.delete(it.photoPath) }
        sections = sections.filterNot { it.id == id }
        // Orphaned people are removed too, so nothing points at a missing section.
        people.filter { it.sectionId == id }.forEach { ImageStore.delete(it.photoPath) }
        people = people.filterNot { it.sectionId == id }
        saveSections(); savePeople()
    }

    // ----------------------------------------------------------------- People
    fun addPerson(name: String, phone: String?, sectionId: String, photoPath: String? = null) {
        val p = Person(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            phone = phone?.trim()?.ifBlank { null },
            sectionId = sectionId,
            photoPath = photoPath,
        )
        people = people + p
        savePeople()
    }

    /** Edit an existing person's details (name, phone, time cycle, photo). */
    fun updatePerson(id: String, name: String, phone: String?, sectionId: String, photoPath: String?) {
        val existing = people.firstOrNull { it.id == id } ?: return
        if (existing.photoPath != photoPath) ImageStore.delete(existing.photoPath)
        people = people.map {
            if (it.id == id) it.copy(
                name = name.trim(),
                phone = phone?.trim()?.ifBlank { null },
                sectionId = sectionId,
                photoPath = photoPath,
            ) else it
        }
        savePeople()
    }

    /** Replace a person's photo, deleting the previous file if any. */
    fun setPersonPhoto(personId: String, photoPath: String?) {
        val existing = people.firstOrNull { it.id == personId } ?: return
        if (existing.photoPath != photoPath) ImageStore.delete(existing.photoPath)
        people = people.map { if (it.id == personId) it.copy(photoPath = photoPath) else it }
        savePeople()
    }

    fun deletePerson(id: String) {
        people.firstOrNull { it.id == id }?.let { ImageStore.delete(it.photoPath) }
        people = people.filterNot { it.id == id }
        savePeople()
    }

    // ------------------------------------------------------------------ Calls
    /** Mark [personId] as called today and update today's plan. */
    fun markCalled(personId: String, epochDay: Long = today()) {
        calls = calls + CallRecord(personId, epochDay)
        saveCalls()
        // reflect it in today's stored plan if there is one
        val plan = dailyPlan()
        if (plan != null && plan.epochDay == epochDay && personId in plan.personIds) {
            saveDailyPlan(plan.copy(doneIds = plan.doneIds + personId))
        }
    }

    /** The most recent day [personId] was called, or null if never. */
    fun lastCallDay(personId: String): Long? =
        calls.filter { it.personId == personId }.maxOfOrNull { it.epochDay }

    // --------------------------------------------------------------- Settings
    fun updateSettings(hour: Int, minute: Int) {
        settings = Settings(hour, minute)
        prefs.edit().putString("settings", JSONObject().apply {
            put("hour", hour); put("minute", minute)
        }.toString()).apply()
    }

    // ------------------------------------------------------------- Daily plan
    fun dailyPlan(): DailyPlan? {
        val raw = prefs.getString("dailyplan", null) ?: return null
        val o = JSONObject(raw)
        val ids = o.getJSONArray("ids").toStringList()
        val done = o.getJSONArray("done").toStringList().toSet()
        return DailyPlan(o.getLong("day"), ids, done)
    }

    fun saveDailyPlan(plan: DailyPlan) {
        prefs.edit().putString("dailyplan", JSONObject().apply {
            put("day", plan.epochDay)
            put("ids", JSONArray(plan.personIds))
            put("done", JSONArray(plan.doneIds.toList()))
        }.toString()).apply()
        currentPlan = plan   // notify any Compose observers
    }

    // ----------------------------------------------------------- JSON helpers
    private fun loadSections(): List<Section> =
        prefs.getString("sections", null)?.let { raw ->
            JSONArray(raw).map { o ->
                Section(
                    o.getString("id"), o.getString("name"), o.getInt("period"), o.getLong("anchor"),
                    if (o.isNull("photoPath")) null else o.optString("photoPath").ifBlank { null },
                )
            }
        } ?: emptyList()

    private fun saveSections() {
        val arr = JSONArray()
        sections.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id); put("name", s.name); put("period", s.periodDays); put("anchor", s.anchorEpochDay)
                put("photoPath", s.photoPath ?: JSONObject.NULL)
            })
        }
        prefs.edit().putString("sections", arr.toString()).apply()
    }

    private fun loadPeople(): List<Person> =
        prefs.getString("people", null)?.let { raw ->
            JSONArray(raw).map { o ->
                Person(
                    o.getString("id"),
                    o.getString("name"),
                    if (o.isNull("phone")) null else o.optString("phone").ifBlank { null },
                    o.getString("sectionId"),
                    if (o.isNull("photoPath")) null else o.optString("photoPath").ifBlank { null },
                )
            }
        } ?: emptyList()

    private fun savePeople() {
        val arr = JSONArray()
        people.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id); put("name", p.name)
                put("phone", p.phone ?: JSONObject.NULL)
                put("sectionId", p.sectionId)
                put("photoPath", p.photoPath ?: JSONObject.NULL)
            })
        }
        prefs.edit().putString("people", arr.toString()).apply()
    }

    private fun loadCalls(): List<CallRecord> =
        prefs.getString("calls", null)?.let { raw ->
            JSONArray(raw).map { o -> CallRecord(o.getString("personId"), o.getLong("epochDay")) }
        } ?: emptyList()

    private fun saveCalls() {
        val arr = JSONArray()
        calls.forEach { c ->
            arr.put(JSONObject().apply { put("personId", c.personId); put("epochDay", c.epochDay) })
        }
        prefs.edit().putString("calls", arr.toString()).apply()
    }

    private fun loadSettings(): Settings =
        prefs.getString("settings", null)?.let { raw ->
            val o = JSONObject(raw)
            Settings(o.optInt("hour", 9), o.optInt("minute", 0))
        } ?: Settings()

    companion object {
        @Volatile private var instance: Repository? = null
        fun get(context: Context): Repository =
            instance ?: synchronized(this) {
                instance ?: Repository(context).also { instance = it }
            }

        fun today(): Long = LocalDate.now().toEpochDay()
    }
}

// --- small JSONArray extensions to keep the code above readable ---
private inline fun <T> JSONArray.map(block: (JSONObject) -> T): List<T> =
    (0 until length()).map { block(getJSONObject(it)) }

private fun JSONArray.toStringList(): List<String> =
    (0 until length()).map { getString(it) }
