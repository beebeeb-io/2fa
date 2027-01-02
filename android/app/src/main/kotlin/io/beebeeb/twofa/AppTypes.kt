package io.beebeeb.twofa

import androidx.compose.runtime.Immutable
import uniffi.beebeeb_uniffi.OtpException
import uniffi.beebeeb_uniffi.OtpGroup
import uniffi.beebeeb_uniffi.OtpItem
import uniffi.beebeeb_uniffi.otpSpaced

/**
 * The codes in the order of the person: the favorites, then the rest. [fromPass]: those of Beebeeb Pass, which can only be seen and copied
 * here. They are in nothing else: [all] and [find] are about the own codes.
 */
@Immutable
data class CodeList(
    val favorites: List<OtpItem>,
    val rest: List<OtpItem>,
    val groups: List<OtpGroup>,
    val trash: List<OtpItem>,
    val fromPass: List<OtpItem>,
) {
    val all: List<OtpItem> = favorites + rest
    private val own: Map<String, OtpItem> = all.associateBy { it.id }
    private val any: Map<String, OtpItem> = own + fromPass.associateBy { it.id }
    fun find(id: String): OtpItem? = own[id]
    /** Also one from Pass. Only for searching and copying. */
    fun findAny(id: String): OtpItem? = any[id]
    fun group(id: String?): OtpGroup? = groups.find { it.id == id }
}

/** A counter code that was just made. [used] is the number it was made with. What stands on the screen is what a tap copies: see [standsAt]. */
class CounterShown(val code: String, val used: ULong, val madeAtMs: Long) {
    val digits: String = otpSpaced(code)

    /**
     * It is on the screen for 2 minutes, or 30 seconds when codes are hidden ([hide]). [now] can be a little before the code was made: the clock
     * of the screen goes on once a second. When somebody sets the clock back further than that, the code is gone.
     */
    fun standsAt(now: Long, hide: Boolean): Boolean = now in madeAtMs - 2_000L until madeAtMs + if (hide) 30_000L else 120_000L
}

/** What happened to a row a moment ago. Not in the vault, and gone with the app. */
@Immutable
data class Marks(
    /** The row that says "Copied", for 2 seconds. */
    val copied: String? = null,
    /** The new row, shortly tinted. */
    val added: String? = null,
    /** With "Hide codes until tapped": the time until which a code may be read. */
    val shown: Map<String, Long> = emptyMap(),
    val counters: Map<String, CounterShown> = emptyMap(),
)

/** What one row shows of [Marks]: only its own. */
@Immutable
data class RowMark(
    val copied: Boolean = false,
    val added: Boolean = false,
    val shownUntil: Long = 0,
    val counter: CounterShown? = null,
)

fun Marks.of(id: String): RowMark = RowMark(
    copied = copied == id,
    added = added == id,
    shownUntil = shown[id] ?: 0,
    counter = counters[id],
)

/**
 * The one banner above the list, the most important first. What is wrong with the account itself (`AccountGate.Banner`) stands above it and
 * never takes its place: a frozen account can last, and a backup matters most then.
 */
sealed interface CodesBanner {
    /** The codes are gone from the account. The app also opens that question by itself. */
    data object EmptiedElsewhere : CodesBanner
    /** The codes on the account were locked with another key. */
    data object MasterKeyChanged : CodesBanner
    /** Sync waits until somebody signs in again. */
    data object SignedOut : CodesBanner
    /** The code of the person's own Beebeeb account is in no backup file. There is no way to close this one. */
    data class OwnAccountCode(val id: String) : CodesBanner
    /** The account holds as many codes as it can. */
    data object LimitReached : CodesBanner
    /** The codes are only on this phone. */
    data object NoBackup : CodesBanner
    /** Codes were added or changed since the last backup file. */
    data class BackupBehind(val codes: Int) : CodesBanner
}

/** A message at the bottom of whatever screen is on top. */
class Message(val text: String, val action: String? = null, val onAction: () -> Unit = {})

sealed interface SaveResult {
    class Saved(val id: String) : SaveResult
    /** Such a code is on the list or in the Trash. */
    class AlreadyHere(val id: String) : SaveResult
    /** [why] is null when the vault is not open. The screen says it. */
    class Failed(val why: OtpException?) : SaveResult
}
