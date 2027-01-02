package io.beebeeb.twofa

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/**
 * Files or pictures that another app shared: addresses only, nothing is read yet. Never more than 40 pictures or 1 file. [left]: how many
 * more were shared, which are not read.
 */
class HandedOver(val file: Uri?, val pictures: List<Uri>, val left: Int = 0)

/**
 * What another app shared, or null when nothing usable is in [intent]. [typeOf] says what an address holds. It is asked only when the other
 * app did not say that it shares pictures, and blocks for as long as the app behind the address likes.
 */
internal fun handedOver(context: Context, intent: Intent, typeOf: (Uri) -> String?): HandedOver? = try {
    val addresses = addressesIn(intent).filter { isOfAnotherApp(context, it) }
    val looked = addresses.take(MAX_PICTURES)
    val (pictures, files) = if (isPicture(intent.type)) looked to emptyList() else looked.partition { isPicture(typeOf(it)) }
    when {
        files.isNotEmpty() -> HandedOver(files.first(), emptyList(), left = addresses.size - 1)
        pictures.isNotEmpty() -> HandedOver(null, pictures, left = addresses.size - pictures.size)
        else -> null
    }
} catch (_: RuntimeException) {
    // Another app made this, and it may be wrong in any way.
    null
}

private fun isPicture(type: String?): Boolean = type?.startsWith("image/") == true

private fun addressesIn(intent: Intent): List<Uri> {
    val extra = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
    } else {
        listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
    }
    val clip = intent.clipData
    return extra.ifEmpty { if (clip == null) emptyList() else (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }.distinct()
}

/** Not the path of a file, and not a provider of our own: this app may read those where the app that shares may not. */
private fun isOfAnotherApp(context: Context, uri: Uri): Boolean {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
    // "10@name" is the provider `name` for user 10 of the phone.
    val authority = uri.authority?.substringAfterLast('@')
    if (authority.isNullOrEmpty() || authority.startsWith(context.packageName)) return false
    return context.packageManager.resolveContentProvider(authority, 0)?.packageName != context.packageName
}

private const val MAX_PICTURES = 40
