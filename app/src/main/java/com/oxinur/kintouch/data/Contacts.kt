package com.oxinur.kintouch.data

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone

/** One contact suggestion: a name, a phone number, and optional photo Uri string. */
data class ContactHit(
    val name: String,
    val number: String,
    val photoUri: String?,
)

/**
 * Searches the phone's contacts for names or numbers matching [query].
 * Requires the READ_CONTACTS permission to have been granted; if it isn't,
 * the query simply returns an empty list (no crash).
 */
object Contacts {

    fun search(context: Context, query: String, limit: Int = 6): List<ContactHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()

        val projection = arrayOf(
            Phone.DISPLAY_NAME,
            Phone.NUMBER,
            Phone.PHOTO_URI,
        )
        val selection = "${Phone.DISPLAY_NAME} LIKE ? OR ${Phone.NUMBER} LIKE ?"
        val args = arrayOf("%$q%", "%$q%")

        val seen = HashSet<String>()
        val results = ArrayList<ContactHit>()
        try {
            context.contentResolver.query(
                Phone.CONTENT_URI, projection, selection, args,
                "${Phone.DISPLAY_NAME} ASC",
            )?.use { c ->
                val nameIdx = c.getColumnIndex(Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(Phone.NUMBER)
                val photoIdx = c.getColumnIndex(Phone.PHOTO_URI)
                while (c.moveToNext() && results.size < limit) {
                    val name = c.getString(nameIdx) ?: continue
                    val number = c.getString(numIdx)?.trim() ?: continue
                    // De-duplicate on name+number (one contact can have several rows).
                    val key = "$name|${number.filter { it.isDigit() }}"
                    if (seen.add(key)) {
                        results.add(ContactHit(name, number, c.getString(photoIdx)))
                    }
                }
            }
        } catch (_: SecurityException) {
            // permission not granted -> just return what we have (likely empty)
        }
        return results
    }
}
