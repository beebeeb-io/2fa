package io.beebeeb.twofa.importing

import androidx.annotation.StringRes
import io.beebeeb.twofa.FileTrouble
import io.beebeeb.twofa.R
import uniffi.beebeeb_uniffi.OtpSkipReason
import uniffi.beebeeb_uniffi.OtpSource

/** The name of the app a file is from. */
internal val OtpSource.title: Int
    @StringRes get() = when (this) {
        OtpSource.GOOGLE_AUTHENTICATOR -> R.string.import_google
        OtpSource.AEGIS -> R.string.import_aegis
        OtpSource.TWO_FAS -> R.string.import_twofas
        OtpSource.ENTE_AUTH -> R.string.import_ente
        OtpSource.RAIVO -> R.string.import_raivo
        OtpSource.PLAIN_LINKS -> R.string.import_links
        OtpSource.BEEBEEB_BACKUP -> R.string.import_backup_file
    }

/** A letter and its colour, 1 to 8, in the place of a logo. */
internal val OtpSource.tile: Pair<String, Int>
    get() = when (this) {
        OtpSource.GOOGLE_AUTHENTICATOR -> "G" to 1
        OtpSource.AEGIS -> "A" to 2
        OtpSource.TWO_FAS -> "2" to 6
        OtpSource.ENTE_AUTH -> "E" to 8
        OtpSource.RAIVO -> "R" to 7
        OtpSource.PLAIN_LINKS -> "L" to 3
        OtpSource.BEEBEEB_BACKUP -> "B" to 5
    }

/** One thing to do in the other app. [more] is said in a smaller line under it. */
internal class Step(@param:StringRes val text: Int, @param:StringRes val more: Int? = null)

/** How to get the codes out of that app. */
internal val OtpSource.steps: List<Step>
    get() = when (this) {
        OtpSource.GOOGLE_AUTHENTICATOR -> listOf(
            Step(R.string.import_google_1, R.string.import_google_1_more),
            Step(R.string.import_google_2, R.string.import_google_2_more),
            Step(R.string.import_google_3),
        )
        OtpSource.AEGIS -> listOf(Step(R.string.import_aegis_1), Step(R.string.import_aegis_2), Step(R.string.import_other_phone))
        OtpSource.TWO_FAS -> listOf(Step(R.string.import_twofas_1), Step(R.string.import_twofas_2), Step(R.string.import_other_phone))
        OtpSource.ENTE_AUTH -> listOf(Step(R.string.import_ente_1), Step(R.string.import_ente_2), Step(R.string.import_other_phone))
        OtpSource.RAIVO -> listOf(Step(R.string.import_raivo_1), Step(R.string.import_raivo_2), Step(R.string.import_other_phone))
        OtpSource.PLAIN_LINKS -> listOf(Step(R.string.import_links_1), Step(R.string.import_other_phone))
        OtpSource.BEEBEEB_BACKUP -> emptyList()
    }

/** Which password a file of that app wants. */
internal val OtpSource.password: Int
    @StringRes get() = when (this) {
        OtpSource.AEGIS -> R.string.import_password_aegis
        OtpSource.ENTE_AUTH -> R.string.import_password_ente
        OtpSource.RAIVO -> R.string.import_password_raivo
        OtpSource.BEEBEEB_BACKUP -> R.string.import_password_backup
        OtpSource.TWO_FAS, OtpSource.GOOGLE_AUTHENTICATOR, OtpSource.PLAIN_LINKS -> R.string.import_password_file
    }

internal val OtpSkipReason.words: Int
    @StringRes get() = when (this) {
        OtpSkipReason.STEAM_CODE -> R.string.import_skip_steam
        OtpSkipReason.UNKNOWN_KIND -> R.string.import_skip_kind
        OtpSkipReason.UNKNOWN_ALGORITHM -> R.string.import_skip_algorithm
        OtpSkipReason.DIGITS_NOT_SUPPORTED -> R.string.import_skip_digits
        OtpSkipReason.NO_KEY -> R.string.import_skip_no_key
        OtpSkipReason.BAD_KEY -> R.string.import_skip_bad_key
        OtpSkipReason.DELETED_THERE -> R.string.import_skip_deleted
    }

internal val FileTrouble.words: Int
    @StringRes get() = when (this) {
        FileTrouble.NotRecognized -> R.string.import_failed_unknown
        FileTrouble.Damaged -> R.string.import_failed_damaged
        FileTrouble.TooLarge -> R.string.import_failed_large
        FileTrouble.NewerVersion -> R.string.import_failed_newer
        FileTrouble.NothingFound -> R.string.import_failed_empty
        FileTrouble.NoMemory -> R.string.import_memory
        // It could not be fetched: a file in the cloud without internet, or one that is gone.
        FileTrouble.Unreadable -> R.string.common_failed
    }
