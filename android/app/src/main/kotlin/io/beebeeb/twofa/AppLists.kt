package io.beebeeb.twofa

import io.beebeeb.twofa.account.Who
import io.beebeeb.twofa.vault.VaultView
import java.text.Collator
import java.util.Locale
import uniffi.beebeeb_uniffi.OtpItem

/** What the vault has from Pass, for the person it belongs to. Until it is known who is signed in, what is there is shown. */
internal fun fromPass(view: VaultView, who: Who): List<OtpItem> = when (who) {
    Who.Loading -> view.snapshot.fromPass
    is Who.SignedIn -> if (view.snapshot.passUserId == who.userId) view.snapshot.fromPass else emptyList()
    is Who.SignedOut -> emptyList()
}

private var collator: Collator? = null
private var collatorLocale: Locale? = null

/** One collator for the language of the phone, made again only when that language changes. */
private fun nameCollator(): Collator {
    val locale = Locale.getDefault()
    val known = collator
    if (known != null && locale == collatorLocale) return known
    return Collator.getInstance(locale).apply { strength = Collator.SECONDARY }.also {
        collator = it
        collatorLocale = locale
    }
}

internal fun inOrder(view: VaultView, order: Order, fromPass: List<OtpItem>): CodeList {
    val (favorites, rest) = view.snapshot.items.partition { it.favorite }
    val ordered: (List<OtpItem>) -> List<OtpItem> = when (order) {
        Order.Own -> { items -> items }
        Order.Name -> {
            val byName = nameCollator().let { names ->
                Comparator<OtpItem> { a, b -> names.compare(a.service, b.service) }
                    .then { a, b -> names.compare(a.account, b.account) }
            }
            ({ items -> items.sortedWith(byName) })
        }
    }
    return CodeList(ordered(favorites), ordered(rest), view.snapshot.groups, view.snapshot.trash, ordered(fromPass))
}
