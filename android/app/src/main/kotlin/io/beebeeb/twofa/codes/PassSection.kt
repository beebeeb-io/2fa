package io.beebeeb.twofa.codes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.beebeeb.kit.AHeading
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Marks
import io.beebeeb.twofa.R
import uniffi.beebeeb_uniffi.OtpItem

/**
 * The codes from Beebeeb Pass, under the own ones; nothing when there are none. A tap copies, and that is all that can be done with them here.
 * [first]: nothing stands above the heading. [explained]: with the line that says where they are changed.
 */
internal fun LazyListScope.passSection(
    app: AppModel,
    items: List<OtpItem>,
    marks: State<Marks>,
    now: LongState,
    hide: Boolean,
    showNext: Boolean,
    first: Boolean,
    explained: Boolean,
) {
    if (items.isEmpty()) return
    item(key = "pass", contentType = LIST_HEADING) { PassHeading(first, explained) }
    itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> LIST_CODE }) { i, item ->
        CodeItem(app, item, marks, now, hide, showNext, line = i > 0, onMore = null, onHold = null)
    }
}

@Composable
private fun PassHeading(first: Boolean, explained: Boolean) = Column {
    AHeading(stringResource(R.string.codes_from_pass), first = first)
    if (explained) {
        Text(
            stringResource(R.string.codes_from_pass_text),
            Modifier.fillMaxWidth().padding(start = AkSize.gutter, end = AkSize.gutter, bottom = 4.dp),
            style = Ak.type.sub,
            color = Ak.colors.sub,
        )
    }
}

/** For the lazy list: what kind of row this is, so that it is reused only among its own kind. */
internal const val LIST_CODE = "code"
internal const val LIST_HEADING = "heading"
