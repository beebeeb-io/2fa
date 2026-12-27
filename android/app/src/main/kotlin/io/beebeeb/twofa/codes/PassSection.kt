package io.beebeeb.twofa.codes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.beebeeb.kit.AHeading
import io.beebeeb.kit.Ak
import io.beebeeb.kit.AkSize
import io.beebeeb.twofa.AppModel
import io.beebeeb.twofa.Marks
import io.beebeeb.twofa.PhoneValues
import io.beebeeb.twofa.R
import io.beebeeb.twofa.vault.LiveCode
import uniffi.beebeeb_uniffi.OtpItem

/**
 * The codes from Beebeeb Pass, under the own ones; nothing when there are none. A tap copies, and that is all that can be done with them here.
 * [first]: nothing stands above the heading. [explained]: with the line that says where they are changed.
 */
internal fun LazyListScope.passSection(
    app: AppModel,
    items: List<OtpItem>,
    codes: Map<String, LiveCode>,
    marks: Marks,
    now: LongState,
    phone: PhoneValues,
    first: Boolean,
    explained: Boolean,
) {
    if (items.isEmpty()) return
    item(key = "pass") { PassHeading(first, explained) }
    itemsIndexed(items, key = { _, item -> item.id }) { i, item ->
        CodeItem(app, item, codes, marks, now, phone, line = i > 0, onMore = null, onHold = null)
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
