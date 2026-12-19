package com.borroldan.movefm.data.home

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.PriorityQueue
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The genre map: genres joined by how they relate (subgenre of, influenced by, played by the same
 * artists). Built once by tools/genre_graph.py from Wikidata and MusicBrainz and bundled with the
 * app, so recommending needs no request. An edge's length says how far apart its genres are, and
 * passing through a genre costs extra, more for broad ones like rock; the distance between two
 * genres is the length of the shortest path.
 */
class GenreGraph(
    /** The name shown for each genre. */
    val names: List<String>,
    /**
     * How many artists Wikidata lists with the genre; -1 for genres that are never recommended:
     * those MusicBrainz does not know, which only connect others, and non-music ones (comedy).
     */
    val artistCounts: IntArray,
    /** The Wikidata items of each genre, whose artists the app asks for. */
    val items: List<List<String>>,
    private val passing: DoubleArray,
    private val byName: Map<String, Int>,
    private val neighbours: Array<IntArray>,
    private val lengths: Array<DoubleArray>,
) {
    val size: Int get() = names.size

    /**
     * The genre with this name. Names the map does not know are tried without their first words,
     * so "japanese indie rock" falls back to "indie rock" and then "rock".
     */
    fun find(name: String): Int? {
        val words = norm(name).split(' ').filter { it.isNotEmpty() }
        for (skip in words.indices) byName[words.drop(skip).joinToString(" ")]?.let { return it }
        return null
    }

    /** The genre with exactly this name or one of its other names (after [norm]); null if none. */
    fun exact(name: String): Int? = byName[norm(name)]

    /**
     * The map's own spelling of a genre name, lower-cased, so that "Drum & Bass", "drum and bass"
     * and "Drum n Bass" are one genre; names the map does not know stay as they are.
     */
    fun canonical(name: String): String = exact(name)?.let { names[it].lowercase() } ?: name

    /**
     * Distances from the nearest of [sources] to every genre, by Dijkstra's algorithm. Passing
     * through one of the sources costs only half: the user's own broad genres reach further.
     */
    fun distances(sources: Collection<Int>): Distances {
        val distance = DoubleArray(size) { Double.POSITIVE_INFINITY }
        val previous = IntArray(size) { -1 }
        val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        for (s in sources) if (s in 0 until size && distance[s] > 0.0) {
            distance[s] = 0.0
            queue += 0.0 to s
        }
        while (queue.isNotEmpty()) {
            val (d, node) = queue.poll()!!
            if (d > distance[node]) continue
            val leave = passing[node] * (if (d == 0.0) SOURCE_PASSING else 1.0)
            for (i in neighbours[node].indices) {
                val next = neighbours[node][i]
                val through = d + leave + lengths[node][i]
                if (through < distance[next]) {
                    distance[next] = through
                    previous[next] = node
                    queue += through to next
                }
            }
        }
        return Distances(distance, previous)
    }

    class Distances(private val distance: DoubleArray, private val previous: IntArray) {
        operator fun get(node: Int): Double = distance[node]

        /** The genres on the shortest path to [node], starting from the source it was reached from. */
        fun path(node: Int): List<Int> = generateSequence(node) { previous[it].takeIf { p -> p >= 0 } }.toList().reversed()
    }

    companion object {
        /** Wikidata names some genres differently; the same table is in GenreRules and the build script. */
        private val SAME_GENRE = mapOf("rock music" to "rock", "pop music" to "pop", "country music" to "country", "folk music" to "folk")
        private val NOT_LETTERS = Regex("[^\\p{L}\\p{N}]+")
        private const val SOURCE_PASSING = 0.5
        private const val FORMAT = 3

        /** Lower case, "&" read as "and", anything but letters and digits as one space. The build script does the same. */
        fun norm(name: String): String {
            val lower = name.trim().lowercase(Locale.ROOT)
            return (SAME_GENRE[lower] ?: lower).replace("&", " and ").split(NOT_LETTERS).filter { it.isNotEmpty() }.joinToString(" ")
        }

        /**
         * Reads the map from its JSON form: nodes as [name, artist count, passing cost × 10,
         * Wikidata items, other names...], edges as [a, b, length × 10].
         */
        fun parse(json: String): GenreGraph {
            val root = Json.parseToJsonElement(json).jsonObject
            check(root.getValue("v").jsonPrimitive.int == FORMAT) { "Unknown genre map format" }
            val nodes = root.getValue("nodes").jsonArray
            val names = ArrayList<String>(nodes.size)
            val counts = IntArray(nodes.size)
            val passing = DoubleArray(nodes.size)
            val items = ArrayList<List<String>>(nodes.size)
            val byName = HashMap<String, Int>()
            nodes.forEachIndexed { i, element ->
                val node = element as JsonArray
                names += node[0].jsonPrimitive.content
                counts[i] = node[1].jsonPrimitive.int
                passing[i] = node[2].jsonPrimitive.int / 10.0
                items += node[3].jsonPrimitive.content.split(' ').filter { it.isNotEmpty() }
                byName.putIfAbsent(norm(names[i]), i)
                for (alias in node.drop(4)) byName.putIfAbsent(alias.jsonPrimitive.content, i)
            }
            val lists = Array(nodes.size) { ArrayList<Pair<Int, Double>>() }
            for (edge in root.getValue("edges").jsonArray) {
                val (a, b, tenths) = edge.jsonArray.map { it.jsonPrimitive.int }
                lists[a] += b to tenths / 10.0
                lists[b] += a to tenths / 10.0
            }
            return GenreGraph(
                names = names,
                artistCounts = counts,
                items = items,
                passing = passing,
                byName = byName,
                neighbours = Array(nodes.size) { i -> IntArray(lists[i].size) { lists[i][it].first } },
                lengths = Array(nodes.size) { i -> DoubleArray(lists[i].size) { lists[i][it].second } },
            )
        }
    }
}

/** Loads the genre map from the app's assets once, on first use. */
@Singleton
class GenreGraphStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    private var graph: GenreGraph? = null

    suspend fun get(): GenreGraph = mutex.withLock {
        graph ?: withContext(Dispatchers.Default) {
            GenreGraph.parse(context.assets.open(ASSET).bufferedReader().use { it.readText() })
        }.also { graph = it }
    }

    private companion object {
        const val ASSET = "genre_graph.json"
    }
}
