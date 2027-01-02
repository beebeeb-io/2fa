package io.beebeeb.twofa.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.beebeeb.kit.ABar
import io.beebeeb.kit.AHero
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages

/** The pages of the help, in their order. */
enum class HelpTopic { FirstCode, CodeNotAccepted, NewPhone, LostPhone, WhatWeSee }

@get:StringRes
internal val HelpTopic.title: Int
    get() = when (this) {
        HelpTopic.FirstCode -> R.string.settings_help_first
        HelpTopic.CodeNotAccepted -> R.string.settings_help_accepted
        HelpTopic.NewPhone -> R.string.settings_help_new
        HelpTopic.LostPhone -> R.string.settings_help_lost
        HelpTopic.WhatWeSee -> R.string.settings_help_see
    }

/** One answer, as plain text. It works without internet. */
@Composable
fun HelpPageScreen(app: AppModel, nav: Nav, topic: HelpTopic) {
    AScreen(bar = { ABar(title = stringResource(R.string.settings_help), onBack = nav::back) }, snackbar = LocalMessages.current) {
        AHero(stringResource(topic.title))
        topic.parts.forEach { part ->
            Column(Modifier.fillMaxWidth().padding(start = AkSize.gutter, end = AkSize.gutter, bottom = 12.dp)) {
                if (part.head != null) {
                    Text(
                        stringResource(part.head),
                        Modifier.padding(top = 4.dp, bottom = 4.dp).semantics { heading() },
                        style = Ak.type.head,
                        color = Ak.colors.ink,
                    )
                }
                part.texts.forEach { Text(stringResource(it), Modifier.padding(bottom = 16.dp), style = Ak.type.body, color = Ak.colors.ink) }
            }
        }
    }
}

private class HelpPart(@param:StringRes val head: Int?, @param:StringRes vararg val texts: Int)

private val HelpTopic.parts: List<HelpPart>
    get() = when (this) {
        HelpTopic.FirstCode -> listOf(
            HelpPart(null, R.string.settings_help_first_text),
            HelpPart(
                R.string.settings_help_first_where_head,
                R.string.settings_help_first_where_find,
                R.string.settings_help_first_where_choose,
            ),
            HelpPart(R.string.settings_help_first_other_head, R.string.settings_help_first_other),
            HelpPart(
                R.string.settings_help_first_same_head,
                R.string.settings_help_first_same_open,
                R.string.settings_help_first_same_picture,
            ),
            HelpPart(R.string.settings_help_first_nokey_head, R.string.settings_help_first_nokey),
            HelpPart(
                R.string.settings_help_first_finish_head,
                R.string.settings_help_first_finish_digits,
                R.string.settings_help_first_finish_backup,
            ),
        )
        HelpTopic.CodeNotAccepted -> listOf(
            HelpPart(null, R.string.settings_help_accepted_clock, R.string.settings_help_accepted_automatic),
            HelpPart(R.string.settings_help_accepted_fresh_head, R.string.settings_help_accepted_fresh),
            HelpPart(R.string.settings_help_accepted_account_head, R.string.settings_help_accepted_account),
            HelpPart(R.string.settings_help_accepted_counter_head, R.string.settings_help_accepted_counter),
            HelpPart(R.string.settings_help_accepted_else_head, R.string.settings_help_accepted_else),
        )
        HelpTopic.NewPhone -> listOf(
            HelpPart(null, R.string.settings_help_new_text),
            HelpPart(R.string.settings_help_new_sync_head, R.string.settings_help_new_sync_old, R.string.settings_help_new_sync_new),
            HelpPart(R.string.settings_help_new_file_head, R.string.settings_help_new_file_old, R.string.settings_help_new_file_new),
            HelpPart(R.string.settings_help_new_copy_head, R.string.settings_help_new_copy),
            HelpPart(R.string.settings_help_new_after_head, R.string.settings_help_new_after),
        )
        HelpTopic.LostPhone -> listOf(
            HelpPart(R.string.settings_help_lost_sync_head, R.string.settings_help_lost_sync, R.string.settings_help_lost_words),
            HelpPart(R.string.settings_help_lost_file_head, R.string.settings_help_lost_file),
            HelpPart(R.string.settings_help_lost_nothing_head, R.string.settings_help_lost_nothing),
            HelpPart(R.string.settings_help_lost_phone_head, R.string.settings_help_lost_phone, R.string.settings_help_lost_opened),
        )
        HelpTopic.WhatWeSee -> listOf(
            HelpPart(R.string.settings_help_see_alone_head, R.string.settings_help_see_alone),
            HelpPart(
                R.string.settings_help_see_sync_head,
                R.string.settings_help_see_record,
                R.string.settings_help_see_count,
                R.string.settings_help_see_deleted,
            ),
            HelpPart(R.string.settings_help_see_account_head, R.string.settings_help_see_account),
            HelpPart(R.string.settings_help_see_file_head, R.string.settings_help_see_file),
            HelpPart(R.string.settings_help_see_check_head, R.string.settings_help_see_check),
        )
    }
