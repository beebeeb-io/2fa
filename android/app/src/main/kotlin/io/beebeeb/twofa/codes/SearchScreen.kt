package io.beebeeb.twofa.codes

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.beebeeb.kit.AEmpty
import io.beebeeb.kit.AHeading
import io.beebeeb.kit.AScreen
import io.beebeeb.kit.ASearchBar
import io.beebeeb.kit.AkIcon
import io.beebeeb.kit.LocalAScreenEnd
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.CodeList
import io.beebeeb.twofa.Nav
import io.beebeeb.twofa.PhoneValues
import io.beebeeb.twofa.R
import io.beebeeb.twofa.ui.LocalMessages
import io.beebeeb.twofa.vault.KeepCodes
import io.beebeeb.twofa.vault.rememberNow
import java.text.Normalizer
import uniffi.beebeeb_uniffi.OtpItem

/** Finds codes by service, account, note and group. Those from Pass stand under their own heading; what was copied last is one list. */
@Composable
fun SearchScreen(app: AppModel, nav: Nav) {
    val list by app.list.collectAsStateWithLifecycle()
    val phoneNow by app.phone.collectAsStateWithLifecycle()
    val marks = app.marks.collectAsStateWithLifecycle()
    val phone = phoneNow ?: PhoneValues()
    val now = rememberNow()
    KeepCodes(app.vault, app.codes, now)

    var text by rememberSaveable { mutableStateOf("") }
    var menuOf by rememberSaveable { mutableStateOf<String?>(null) }
    val query = text.trim()

    // Read when the page opens and when the field is empty again: a row that is tapped does not jump to the top under the finger.
    var recent by remember { mutableStateOf(app.phone.value?.copiedLast.orEmpty()) }
    LaunchedEffect(query.isEmpty()) { recent = app.phone.value?.copiedLast.orEmpty() }

    // The searchable text of every code, own and from Pass, made once per list; a key press only compares.
    val fields = remember(list) {
        (list?.all.orEmpty() + list?.fromPass.orEmpty()).associate { item ->
            item.id to listOf(item.service, item.account, item.note, list?.group(item.groupId)?.name.orEmpty()).map(::plain)
        }
    }
    val items = remember(list, query, recent, fields) {
        if (query.isEmpty()) recent.mapNotNull { list?.findAny(it) } else list?.found(query, list?.all.orEmpty(), fields).orEmpty()
    }
    val fromPass = remember(list, query, fields) { if (query.isEmpty()) emptyList() else list?.found(query, list?.fromPass.orEmpty(), fields).orEmpty() }
    val own = remember(list) { list?.all.orEmpty().mapTo(mutableSetOf()) { it.id } }
    val nothing = query.isNotEmpty() && items.isEmpty() && fromPass.isEmpty() && list != null
    val rows = rememberLazyListState()
    // Coming back from a code finds the list where it was.
    var scrolledFor by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) {
        if (query == scrolledFor) return@LaunchedEffect
        scrolledFor = query
        rows.scrollToItem(0)
    }
    val page = rememberScrollState()

    AScreen(
        bar = { ASearchBar(text, { text = it }, nav::back, placeholder = stringResource(R.string.codes_search)) },
        snackbar = LocalMessages.current,
        scroll = if (nothing) page else null,
    ) {
        if (nothing) {
            Spacer(Modifier.weight(1f))
            AEmpty(AkIcon.Search, stringResource(R.string.codes_nothing_title, query), text = stringResource(R.string.codes_nothing_text))
            Spacer(Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = rows, contentPadding = PaddingValues(bottom = LocalAScreenEnd.current)) {
                if (query.isEmpty() && items.isNotEmpty()) item(key = "copied") { AHeading(stringResource(R.string.codes_copied_last)) }
                itemsIndexed(items, key = { _, item -> item.id }) { i, item ->
                    CodeItem(
                        app, item, marks, now,
                        hide = phone.hideCodes,
                        showNext = phone.showNext,
                        line = i > 0,
                        onMore = if (item.id in own) ({ menuOf = item.id }) else null,
                        onHold = if (item.id in own) ({ menuOf = item.id }) else null,
                    )
                }
                passSection(
                    app, fromPass, marks, now,
                    hide = phone.hideCodes,
                    showNext = phone.showNext,
                    first = items.isEmpty(),
                    explained = false,
                )
            }
        }
    }

    menuOf?.let { list?.find(it) }?.let { item -> CodeMenuSheet(app, nav, item, onDismiss = { menuOf = null }) }
}

/** Those of [items] with every word of [query] somewhere in their fields, with or without accents. */
private fun CodeList.found(query: String, items: List<OtpItem>, fields: Map<String, List<String>>): List<OtpItem> {
    val words = plain(query).split(' ').filter { it.isNotEmpty() }
    return items.filter { item ->
        val itemFields = fields[item.id].orEmpty()
        words.all { word -> itemFields.any { word in it } }
    }
}

private fun plain(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").replace(SPACES, " ").lowercase()

private val ACCENTS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")
