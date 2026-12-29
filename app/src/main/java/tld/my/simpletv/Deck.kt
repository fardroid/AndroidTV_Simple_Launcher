package tld.my.simpletv

import kotlin.random.Random

/** The order of a slideshow's pictures (Simple LG launcher's src/ui/deck.h): as they are listed, or a shuffled deck, every picture
 *  once before any comes again and never the same one twice in a row. */
class Deck(private val rng: Random = Random.Default) {
    private val cards = ArrayList<String>()

    /** The one after `last`; null with no pictures. */
    fun next(files: List<String>, last: String?, shuffled: Boolean): String? {
        if (files.isEmpty()) return null
        if (!shuffled) return files[(files.indexOf(last) + 1) % files.size]
        // a picture taken away since is not in it any more; a new one comes before the others come again
        cards.retainAll(files.toSet())
        known.retainAll(files.toSet())
        if (cards.isNotEmpty()) files.filter { it !in known }.forEach { cards.add(rng.nextInt(cards.size + 1), it) }
        known.addAll(files)
        if (cards.isEmpty()) cards.addAll(files.shuffled(rng))
        if (cards.size > 1 && cards[0] == last) { val k = 1 + rng.nextInt(cards.size - 1); cards[0] = cards[k].also { cards[k] = cards[0] } }
        val out = cards.removeAt(0)
        return if (out == last && files.size > 1) next(files, last, true) else out      // it was the deck's only one left
    }

    private val known = HashSet<String>()
}
