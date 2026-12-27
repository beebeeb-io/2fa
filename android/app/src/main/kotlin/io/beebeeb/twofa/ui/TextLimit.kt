package io.beebeeb.twofa.ui

/** The service, the account and the name of a group. Core cuts off what is longer without a word, so the fields stop there. */
internal const val NAME_MOST = 300
internal const val NOTE_MOST = 2_000

/** The start of the text, at most [most] characters as core counts them: an emoji that takes two places in the string is one. */
internal fun String.upTo(most: Int): String = if (codePointCount(0, length) <= most) this else substring(0, offsetByCodePoints(0, most))
