package io.novemberfork.hippiewidgets.core

/** What it's called in the Play Console. Permanent once it's made there. */
const val FULL_VERSION = "full_version"

/** One thing Google says this person bought, or is still paying for. */
class Receipt(val product: String, val paid: Boolean)

/** Whether the full version is theirs. Kept on the phone, so it holds
 *  without a connection. */
enum class Bought {
    NO, WAITING, YES;

    companion object {
        fun of(text: String?) = entries.firstOrNull { it.name == text } ?: NO
    }
}

/** What Google's answer means. `receipts` is null when there was none, and
 *  then nothing changes: being offline mustn't take it away. */
fun bought(receipts: List<Receipt>?, before: Bought): Bought {
    val ours = receipts?.filter { it.product == FULL_VERSION } ?: return before
    return when {
        ours.any { it.paid } -> Bought.YES
        ours.isNotEmpty() -> Bought.WAITING
        else -> Bought.NO
    }
}
