package io.beebeeb.twofa.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AGroup
import io.beebeeb.kit.ALead
import io.beebeeb.kit.ARow
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.AkIcon
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.Route
import io.beebeeb.twofa.account.GatePage
import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.ui.Tabs
import io.beebeeb.twofa.vault.VaultView
import uniffi.beebeeb_uniffi.OtpSyncOutcome

/** The tab Settings. */
@Composable
fun SettingsScreen(app: AppModel, nav: Nav) {
    val who by app.gate.who.collectAsStateWithLifecycle()
    val lock by app.gate.lock.collectAsStateWithLifecycle()
    val view by app.view.collectAsStateWithLifecycle()
    val now by rememberSlowNow()

    AScreen(
        bar = { ABar(title = stringResource(R.string.settings_title), root = true) },
        nav = { Tabs(nav, Route.Settings) },
        snackbar = LocalMessages.current,
    ) {
        AGroup(first = true) {
            if (who is Who.SignedOut) {
                item {
                    ARow(
                        title = stringResource(R.string.settings_sign_in),
                        lead = ALead.Tile(AkIcon.Person),
                        sub = stringResource(R.string.settings_sign_in_text),
                        wrap = true,
                        onClick = { nav.go(Route.SignIn()) },
                    )
                }
            } else {
                // While the stored session is still read this row waits by itself.
                item { app.gate.PersonRow(onClick = { nav.go(Route.Account(GatePage.Home.name)) }) }
            }
            // Paused sync has to be within reach too, to turn it off without signing in.
            if (who is Who.SignedIn || view?.sync?.on == true) {
                item {
                    // The same rule as the banner above the codes.
                    val paused = who is Who.SignedOut || view?.sync?.outcome is OtpSyncOutcome.SignedOut
                    Link(AkIcon.Sync, R.string.settings_sync, syncValue(view, now, paused)) { nav.go(Route.Sync) }
                }
            }
            if (who is Who.SignedIn) {
                // The page of a device that asks to be signed in sends people here.
                item { Link(AkIcon.Scan, R.string.settings_new_device) { nav.go(Route.Account(GatePage.ApproveSignIn.name)) } }
            }
        }
        AGroup(title = stringResource(R.string.settings_safety)) {
            item {
                Link(AkIcon.Lock, R.string.settings_app_lock, stringResource(if (lock.on) R.string.settings_on else R.string.settings_off)) {
                    nav.go(Route.Account(GatePage.AppLock.name))
                }
            }
            item { Link(AkIcon.Export, R.string.settings_backup, backupValue(view, now)) { nav.go(Route.Backup) } }
        }
        AGroup(title = stringResource(R.string.settings_codes)) {
            item { Link(AkIcon.Otp, R.string.settings_codes) { nav.go(Route.CodeSettings) } }
            item { Link(AkIcon.Folder, R.string.settings_groups) { nav.go(Route.Groups) } }
            item {
                val trashed = view?.snapshot?.trash?.size ?: 0
                Link(AkIcon.Trash, R.string.settings_trash, trashed.takeIf { it > 0 }?.toString()) { nav.go(Route.Trash) }
            }
        }
        AGroup(title = stringResource(R.string.settings_about)) {
            item { Link(AkIcon.Help, R.string.settings_help) { nav.go(Route.Help) } }
            item { Link(AkIcon.Info, R.string.settings_about) { nav.go(Route.About) } }
        }
    }
}

@Composable
private fun Link(icon: AkIcon, title: Int, value: String? = null, onClick: () -> Unit) =
    ARow(stringResource(title), lead = ALead.Tile(icon), value = value, onClick = onClick)

@Composable
private fun syncValue(view: VaultView?, now: Long, paused: Boolean): String? {
    val sync = view?.sync ?: return null
    val last = sync.lastSyncedMs
    return when {
        !sync.on -> stringResource(R.string.settings_off)
        paused -> stringResource(R.string.settings_paused)
        sync.outcome is OtpSyncOutcome.NotEnabled -> stringResource(R.string.settings_off)
        last == null -> stringResource(R.string.settings_on)
        else -> stringResource(R.string.settings_on_since, moment(last, now, justNow = true))
    }
}

@Composable
private fun backupValue(view: VaultView?, now: Long): String? {
    if (view == null) return null
    val last = view.backup.lastSavedMs ?: return stringResource(R.string.settings_backup_none)
    return moment(last, now, justNow = false).replaceFirstChar { it.titlecase() }
}
