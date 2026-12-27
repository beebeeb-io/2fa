package io.beebeeb.twofa

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class Order { Own, Name }

/**
 * How things stood when the person signed out: what the question afterwards needs and nobody can know by then. [waiting]: changes that did
 * not reach the account. [onAccount]: the account has these codes. [onlyCopy]: the code of the account itself is in here and nowhere else.
 * [copyThere]: sync was off, and the account still has the codes of the last sync.
 * [checked]: the sync just before signing out got through, so what is known of the account was true at that moment.
 */
data class Leaving(val waiting: Int, val onAccount: Boolean, val onlyCopy: Boolean, val copyThere: Boolean = false, val checked: Boolean = false)

data class PhoneValues(
    /** Codes read "••• •••" until they are tapped. */
    val hideCodes: Boolean = false,
    /** The next code under the row in the last 5 seconds. */
    val showNext: Boolean = true,
    /** A tap in the last 5 seconds copies the next code. */
    val copyNext: Boolean = false,
    val order: Order = Order.Own,
    val firstStartDone: Boolean = false,
    /** The sheet after the first code is shown once. */
    val secondCopyShown: Boolean = false,
    val backupBannerClosedAt: Long? = null,
    val backupBannerCodes: Int = 0,
    /** The person is signing out, or did and has not said yet what becomes of the codes. */
    val leaving: Leaving? = null,
    /** Somebody signed in and was not asked yet whether to sync. */
    val askSync: Boolean = false,
    /** The codes the person keeps in Beebeeb Pass stand in the list too, while they are signed in. */
    val fromPass: Boolean = true,
    /** Ids of the codes copied last, newest first, at most 5. */
    val copiedLast: List<String> = emptyList(),
)

/** Choices that belong to this phone. Nothing secret: no code, no key, no name of a service. */
class PhoneSettings(context: Context, scope: CoroutineScope) {
    // Outside every backup, like the vault: another phone starts with its own warnings.
    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { File(context.noBackupFilesDir, "settings/phone.preferences_pb") }

    /** Null until they are read, a moment after the app starts. */
    val values: StateFlow<PhoneValues?> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { p ->
            val standard = PhoneValues()
            PhoneValues(
                hideCodes = p[HIDE] ?: standard.hideCodes,
                showNext = p[SHOW_NEXT] ?: standard.showNext,
                copyNext = p[COPY_NEXT] ?: standard.copyNext,
                order = Order.entries.find { it.name == p[ORDER] } ?: standard.order,
                firstStartDone = p[FIRST_START] ?: standard.firstStartDone,
                secondCopyShown = p[SECOND_COPY] ?: standard.secondCopyShown,
                backupBannerClosedAt = p[BANNER_AT],
                backupBannerCodes = p[BANNER_CODES] ?: standard.backupBannerCodes,
                leaving = p[LEAVING]?.let(::leavingFrom),
                askSync = p[ASK_SYNC] ?: standard.askSync,
                fromPass = p[FROM_PASS] ?: standard.fromPass,
                copiedLast = p[COPIED].orEmpty().split(',').filter { it.isNotEmpty() },
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun setHideCodes(on: Boolean) = write(HIDE, on)
    suspend fun setShowNext(on: Boolean) = write(SHOW_NEXT, on)
    suspend fun setCopyNext(on: Boolean) = write(COPY_NEXT, on)
    suspend fun setOrder(order: Order) = write(ORDER, order.name)
    suspend fun setFirstStartDone() = write(FIRST_START, true)
    suspend fun setSecondCopyShown() = write(SECOND_COPY, true)

    suspend fun setLeaving(leaving: Leaving?) = edit { p ->
        if (leaving == null) {
            p.remove(LEAVING)
        } else {
            p[LEAVING] = "${leaving.waiting},${leaving.onAccount},${leaving.onlyCopy},${leaving.copyThere},${leaving.checked}"
        }
    }

    suspend fun setAskSync(on: Boolean) = write(ASK_SYNC, on)
    suspend fun setFromPass(on: Boolean) = write(FROM_PASS, on)

    private fun leavingFrom(text: String): Leaving {
        val parts = text.split(',')
        return Leaving(
            waiting = parts.getOrNull(0)?.toIntOrNull() ?: 0,
            onAccount = parts.getOrNull(1).toBoolean(),
            onlyCopy = parts.getOrNull(2).toBoolean(),
            // A text of an older version has three or four parts. What is missing counts as false, so red asks for proof.
            copyThere = parts.getOrNull(3).toBoolean(),
            checked = parts.getOrNull(4).toBoolean(),
        )
    }

    suspend fun closeBackupBanner(codes: Int) = edit {
        it[BANNER_AT] = System.currentTimeMillis()
        it[BANNER_CODES] = codes
    }

    suspend fun rememberCopied(id: String) = edit { p ->
        p[COPIED] = (listOf(id) + p[COPIED].orEmpty().split(',').filter { it.isNotEmpty() && it != id }).take(COPIED_MOST).joinToString(",")
    }

    /** Codes that no longer exist leave no trace here. */
    suspend fun keepOnly(ids: Set<String>) {
        val known = values.value?.copiedLast ?: return
        if (known.all { it in ids }) return
        edit { p -> p[COPIED] = p[COPIED].orEmpty().split(',').filter { it in ids }.joinToString(",") }
    }

    private suspend fun <T> write(key: Preferences.Key<T>, value: T) = edit { it[key] = value }

    /** A phone without room keeps the old choice; that is no reason to stop. False then, for who has to say it. */
    private suspend fun edit(change: (MutablePreferences) -> Unit): Boolean = try {
        store.edit { change(it) }
        true
    } catch (_: IOException) {
        false
    }

    private companion object {
        const val COPIED_MOST = 5
        val HIDE = booleanPreferencesKey("hide-codes")
        val SHOW_NEXT = booleanPreferencesKey("show-next")
        val COPY_NEXT = booleanPreferencesKey("copy-next")
        val ORDER = stringPreferencesKey("order")
        val FIRST_START = booleanPreferencesKey("first-start-done")
        val SECOND_COPY = booleanPreferencesKey("second-copy-shown")
        val BANNER_AT = longPreferencesKey("backup-banner-closed-at")
        val BANNER_CODES = intPreferencesKey("backup-banner-codes")
        val LEAVING = stringPreferencesKey("leaving")
        val ASK_SYNC = booleanPreferencesKey("ask-sync")
        val FROM_PASS = booleanPreferencesKey("from-pass")
        val COPIED = stringPreferencesKey("copied-last")
    }
}
