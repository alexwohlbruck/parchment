package app.parchment.lib.offline.transit

/**
 * Port of `raptor.ts`: earliest-arrival journeys over a saved timetable, at most one per number of rides, each
 * strictly faster than the one with fewer rides.
 */
object Raptor {
    /** Seconds to be at the stop before a departure, after walking to it. */
    const val BOARD_SLACK = 60
    const val MAX_ROUNDS = 5

    sealed interface Leg {
        val depart: Double
        val arrive: Double

        data class Access(val stop: Int, val seconds: Double, override val depart: Double, override val arrive: Double) : Leg
        data class Ride(val pattern: Int, val run: Timetable.Run, val from: Int, val to: Int, override val depart: Double, override val arrive: Double) : Leg
        data class Transfer(val from: Int, val to: Int, val seconds: Double, override val depart: Double, override val arrive: Double) : Leg
        data class Egress(val stop: Int, val seconds: Double, override val depart: Double, override val arrive: Double) : Leg
    }

    data class Journey(val legs: List<Leg>, val depart: Double, val arrive: Double, val rides: Int) {
        val firstRide: Leg.Ride? get() = legs.firstOrNull { it is Leg.Ride } as Leg.Ride?
    }

    private enum class Kind { Access, Ride, Transfer }

    private class Label(
        val kind: Kind,
        val stop: Int,
        val arrive: Double,
        val prev: Int,
        val pattern: Int = 0,
        val run: Timetable.Run = Timetable.Run(0, 0),
        val from: Int = 0,
        val to: Int = 0,
        val seconds: Double = 0.0,
    )

    /** [access] and [egress]: seconds of walking between the ends and each stop in reach; [departAfter] in epoch seconds. */
    data class Query(val access: List<Pair<Int, Double>>, val egress: List<Pair<Int, Double>>, val departAfter: Double)

    private const val NEVER = Double.POSITIVE_INFINITY

    fun plan(tt: Timetable, query: Query): List<Journey> {
        val stopCount = tt.stops.size
        val labels = mutableListOf<Label>()
        val best = DoubleArray(stopCount) { NEVER }
        val bestLabel = IntArray(stopCount) { -1 }
        val bestEver = DoubleArray(stopCount) { NEVER }
        var marked = mutableListOf<Int>()
        var markedSet = mutableSetOf<Int>()
        fun mark(stop: Int) {
            if (markedSet.add(stop)) marked += stop
        }
        for ((stop, seconds) in query.access) {
            val arrive = query.departAfter + seconds
            if (arrive >= best[stop]) continue
            best[stop] = arrive
            bestEver[stop] = arrive
            labels += Label(Kind.Access, stop, arrive, -1, seconds = seconds)
            bestLabel[stop] = labels.size - 1
            mark(stop)
        }
        val runCache = HashMap<Int, List<Timetable.Run>>()
        fun runs(pattern: Int) = runCache.getOrPut(pattern) { tt.runsAround(pattern, kotlin.math.floor(query.departAfter).toLong()) }
        fun destinationBound() = query.egress.fold(NEVER) { acc, (stop, seconds) -> minOf(acc, bestEver[stop] + seconds) }

        val journeys = mutableListOf<Journey>()
        var round = 1
        while (round <= MAX_ROUNDS && marked.isNotEmpty()) {
            val previous = best.copyOf()
            val previousLabel = bestLabel.copyOf()
            val queue = mutableListOf<IntArray>()
            val queued = HashMap<Int, Int>()
            for (stop in marked) for ((pattern, position) in tt.stopPatterns[stop]) {
                val index = queued[pattern]
                if (index != null) {
                    if (position < queue[index][1]) queue[index][1] = position
                } else {
                    queued[pattern] = queue.size
                    queue += intArrayOf(pattern, position)
                }
            }
            val improved = mutableListOf<Int>()
            val improvedSet = mutableSetOf<Int>()
            val bound = destinationBound()
            for ((pattern, start) in queue.map { it[0] to it[1] }) {
                val stops = tt.patternStops[pattern]
                val list = runs(pattern)
                var run: Timetable.Run? = null
                var boardPosition = -1
                var boardLabel = -1
                for (position in start until stops.size) {
                    val stop = stops[position]
                    run?.let { r ->
                        val arrive = tt.arrival(r, position).toDouble()
                        if (arrive < bestEver[stop] && arrive < bound) {
                            best[stop] = arrive
                            bestEver[stop] = arrive
                            labels += Label(Kind.Ride, stop, arrive, boardLabel, pattern, r, boardPosition, position)
                            bestLabel[stop] = labels.size - 1
                            if (improvedSet.add(stop)) improved += stop
                        }
                    }
                    val ready = previous[stop]
                    if (ready == NEVER) continue
                    val earliest = ready + if (labels[previousLabel[stop]].kind == Kind.Access) BOARD_SLACK.toDouble() else 0.0
                    val current = run
                    if (current != null && tt.departure(current, position) <= earliest) continue
                    val next = list.firstOrNull { tt.departure(it, position) >= earliest }
                    if (next != null && (current == null || tt.departure(next, position) < tt.departure(current, position))) {
                        run = next
                        boardPosition = position
                        boardLabel = previousLabel[stop]
                    }
                }
            }
            marked = improved
            markedSet = improvedSet
            for (stop in improved.toList()) for ((to, seconds) in tt.transfers[stop]) {
                val arrive = best[stop] + seconds
                if (arrive >= bestEver[to]) continue
                best[to] = arrive
                bestEver[to] = arrive
                labels += Label(Kind.Transfer, to, arrive, bestLabel[stop], seconds = seconds.toDouble())
                bestLabel[to] = labels.size - 1
                mark(to)
            }
            var arrival = NEVER
            var exit = -1
            var exitSeconds = 0.0
            for ((stop, seconds) in query.egress) {
                val label = bestLabel[stop]
                if (label < 0 || labels[label].kind == Kind.Access) continue
                if (best[stop] + seconds < arrival) {
                    arrival = best[stop] + seconds
                    exit = stop
                    exitSeconds = seconds
                }
            }
            if (exit >= 0 && arrival < (journeys.lastOrNull()?.arrive ?: NEVER)) {
                journeys += reconstruct(tt, labels, bestLabel[exit], exit, exitSeconds, query.departAfter)
            }
            round++
        }
        return journeys
    }

    private fun reconstruct(tt: Timetable, labels: List<Label>, last: Int, exit: Int, egressSeconds: Double, departAfter: Double): Journey {
        val chain = ArrayDeque<Label>()
        var i = last
        while (i >= 0) {
            chain.addFirst(labels[i])
            i = labels[i].prev
        }
        val legs = mutableListOf<Leg>()
        var rides = 0
        for (label in chain) when (label.kind) {
            Kind.Access -> legs += Leg.Access(label.stop, label.seconds, departAfter, label.arrive)
            Kind.Ride -> {
                rides++
                legs += Leg.Ride(label.pattern, label.run, label.from, label.to, tt.departure(label.run, label.from).toDouble(), label.arrive)
            }
            Kind.Transfer -> {
                val previous = legs.lastOrNull()
                val fromStop = if (previous is Leg.Ride) tt.patternStops[previous.pattern][previous.to] else label.stop
                legs += Leg.Transfer(fromStop, label.stop, label.seconds, label.arrive - label.seconds, label.arrive)
            }
        }
        val lastArrive = chain.last().arrive
        val arrive = lastArrive + egressSeconds
        legs += Leg.Egress(exit, egressSeconds, lastArrive, arrive)
        val firstRide = legs.firstOrNull { it is Leg.Ride }
        val first = legs[0]
        if (firstRide != null && first is Leg.Access) {
            val accessArrive = firstRide.depart - BOARD_SLACK
            legs[0] = Leg.Access(first.stop, first.seconds, accessArrive - first.seconds, accessArrive)
        }
        return Journey(legs, legs[0].depart, arrive, rides)
    }
}
