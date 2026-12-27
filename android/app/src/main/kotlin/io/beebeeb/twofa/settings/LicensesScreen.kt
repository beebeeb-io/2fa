package io.beebeeb.twofa.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages

private class Part(val name: String, val license: String)

private const val APACHE = "Apache-2.0"
private const val EITHER = "MIT or Apache-2.0"

/** What the build files of this app and of the shared Android parts bring into it. Tools that only build are not in the app and not here. */
private val inTheApp = listOf(
    Part("AndroidX Activity", APACHE),
    Part("AndroidX Biometric", APACHE),
    Part("AndroidX Browser", APACHE),
    Part("AndroidX CameraX", APACHE),
    Part("AndroidX Core", APACHE),
    Part("AndroidX Credentials", APACHE),
    Part("AndroidX DataStore", APACHE),
    Part("AndroidX Fragment", APACHE),
    Part("AndroidX Lifecycle", APACHE),
    Part("AndroidX Navigation", APACHE),
    Part("Inter", "OFL-1.1"),
    Part("Java Native Access (JNA)", "Apache-2.0 or LGPL-2.1-or-later"),
    Part("JetBrains Mono", "OFL-1.1"),
    Part("Jetpack Compose and Material 3", APACHE),
    Part("Kotlin", APACHE),
    Part("kotlinx.coroutines", APACHE),
    Part("kotlinx.serialization", APACHE),
    Part("OkHttp", APACHE),
    Part("ZXing", APACHE),
)

private val inCore = listOf(
    Part("RustCrypto (AES-GCM, Argon2, ChaCha20-Poly1305, HMAC, PBKDF2, scrypt, SHA-1, SHA-2)", EITHER),
    Part("base64", EITHER),
    Part("bip39", "CC0-1.0"),
    Part("curve25519-dalek and x25519-dalek", "BSD-3-Clause"),
    Part("hyper", "MIT"),
    Part("ICU4X", "Unicode-3.0"),
    Part("opaque-ke", EITHER),
    Part("OpenSSL", APACHE),
    Part("rand", EITHER),
    Part("reqwest", EITHER),
    Part("rusqlite", "MIT"),
    Part("serde", EITHER),
    Part("SQLite", "Public domain"),
    Part("subtle", "BSD-3-Clause"),
    Part("thiserror", EITHER),
    Part("Tokio", "MIT"),
    Part("unicode-normalization", "(MIT or Apache-2.0) and Unicode-3.0"),
    Part("UniFFI", "MPL-2.0"),
    Part("uuid", EITHER),
    Part("voprf", "MIT"),
    Part("zeroize", EITHER),
)

/** Our own license, and the work of others this app is made with. */
@Composable
fun LicensesScreen(app: AppModel, nav: Nav) {
    val open = rememberWeb(app)
    AScreen(bar = { ABar(title = stringResource(R.string.settings_licenses), onBack = nav::back) }, snackbar = LocalMessages.current) {
        AGroup(title = stringResource(R.string.settings_app_name), first = true) {
            item { ARow(OWN_LICENSE, wrap = true, external = true, onClick = { open("$SOURCE/blob/main/LICENSE") }) }
        }
        Parts(stringResource(R.string.settings_made_with), inTheApp)
        Parts(stringResource(R.string.settings_licenses_core), inCore, stringResource(R.string.settings_made_with_text))
    }
}

@Composable
private fun Parts(title: String, parts: List<Part>, footer: String? = null) {
    AGroup(title = title, footer = footer) {
        parts.forEach { part -> item { ARow(part.name, sub = part.license, wrap = true) } }
    }
}

private const val OWN_LICENSE = "GNU Affero General Public License 3"
