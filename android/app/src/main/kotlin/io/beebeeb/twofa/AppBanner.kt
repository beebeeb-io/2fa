package io.beebeeb.twofa

import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.vault.VaultView
import uniffi.beebeeb_uniffi.OtpAccountRisk
import uniffi.beebeeb_uniffi.OtpSyncOutcome
import uniffi.beebeeb_uniffi.OtpSyncState

/** The one banner above the list, or null when there is nothing to say. */
internal fun bannerFor(view: VaultView?, phone: PhoneValues?, who: Who, keyChangedLater: Boolean): CodesBanner? {
    if (view == null || phone == null || who == Who.Loading) return null
    val outcome = view.sync.outcome
    val risk = view.risk
    val codes = view.snapshot.items.size
    val last = view.backup.lastSavedMs
    val now = System.currentTimeMillis()
    return when {
        outcome is OtpSyncOutcome.EmptiedElsewhere -> CodesBanner.EmptiedElsewhere
        // Before a new master key: nothing can be done about that while signed out, and signing in may bring the right key.
        view.sync.on && (who is Who.SignedOut || outcome is OtpSyncOutcome.SignedOut) -> CodesBanner.SignedOut
        outcome is OtpSyncOutcome.KeyChanged && view.sync.on && !keyChangedLater -> CodesBanner.MasterKeyChanged
        risk is OtpAccountRisk.NoOtherCopy -> CodesBanner.OwnAccountCode(risk.id)
        view.sync.on && outcome is OtpSyncOutcome.LimitReached -> CodesBanner.LimitReached
        codes == 0 || accountHasCopy(view.sync) -> null
        last == null -> CodesBanner.NoBackup.takeIf { !bannerStillClosed(phone, codes, now) }
        else -> {
            val changed = view.backup.changedSince
            if (changed == 0u || now - last in 0..BANNER_BEHIND) null
            else CodesBanner.BackupBehind(changed.toInt()).takeIf { !bannerStillClosed(phone, codes, now) }
        }
    }
}

/** The cross keeps a banner away for 7 days, unless there are 5 more codes since. A time in the future counts as not closed. */
private fun bannerStillClosed(phone: PhoneValues, codes: Int, now: Long): Boolean {
    val closed = phone.backupBannerClosedAt ?: return false
    return codes < phone.backupBannerCodes + BANNER_CODES && now - closed in 0..BANNER_TIME
}

/** Everything here is on the account too, where a new phone can read it. */
internal fun accountHasCopy(sync: OtpSyncState): Boolean {
    if (!sync.on || sync.lastSyncedMs == null) return false
    return when (sync.outcome) {
        is OtpSyncOutcome.ReadOnly -> sync.waiting == 0u
        is OtpSyncOutcome.NotEnabled, is OtpSyncOutcome.KeyChanged, is OtpSyncOutcome.EmptiedElsewhere -> false
        else -> true
    }
}

private const val BANNER_CODES = 5
private const val BANNER_TIME = 7L * 24 * 60 * 60 * 1000
private const val BANNER_BEHIND = 24L * 60 * 60 * 1000
