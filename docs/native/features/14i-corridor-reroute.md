# 14i · Corridor rerouting

A missed turn while driving gets a new route at once, from a driving graph of the streets around the route that the app downloads when the drive starts. The server's reroute still runs, and takes over when it arrives. With no connection or a weak one, the local route stays.

Builds on [14e](14e-guidance.md) (off route, rerouting, the guidance engine), [14h](14h-carplay-android-auto.md) (the car screens) and [21](21-offline.md) (the street package, `StreetGraph`, `StreetRouter`).

## Prior art

Navigation SDKs do this and call it a predictive cache or an onboard router:

- **Mapbox Navigation SDK** (Android, iOS) keeps a *predictive cache* of routing tiles in a corridor around the active route and around the destination (`PredictiveCacheOptions`: the route buffer and the destination radius are both settings). Its onboard router uses those tiles, and in *hybrid* mode a reroute tries the online router first and falls back to the onboard one when the request fails or times out. Docs: <https://docs.mapbox.com/android/navigation/guides/advanced/offline/>, <https://docs.mapbox.com/ios/navigation/guides/advanced/offline/>.
- **HERE SDK** (Navigate edition) has an `OfflineRoutingEngine` that reroutes from cached or installed map data, with the same online-first, offline-fallback pattern.
- Many SDKs (Mapbox included) also request route alternatives and switch to one at once when the driver follows it at a fork, which avoids a reroute entirely.

What we take: a corridor around the route plus a buffer at the destination, downloaded when guidance starts; a local route shown immediately; the server's route taking over afterwards. What we leave: tiles. One small graph for the trip is enough for a missed turn and needs no tile cache.

## How it works

1. **Driving starts** (phone, Android Auto, CarPlay): the app posts the remaining driving geometry to `POST /offline/corridor` and keeps the returned graph in memory for the trip (`CorridorStore`). Walking and cycling don't fetch one.
2. **Off route** (14e's detector, plus the faster *turned off* rule below): guidance goes to Rerouting, speaks the reroute prompt once, and runs a local driving A* from the position and heading the location pipeline gives. The result is spliced in as a segment with maneuvers, usually within a frame.
3. **The server reroute** (`POST /directions/reroute`) runs at the same time. When it returns, it takes over from the local route (below). The swap keeps the announcer's progress and doesn't speak "Rerouting" again; the camera stays on the puck because the route under it barely moves.
4. **No connection or a slow one:** the local route stays, and the car stops showing "Can't reroute without a connection" for misses inside the corridor.
5. **Leaving the corridor** (no drivable street within 150 m of the driving ahead), or nearing its end: the app fetches a new corridor around the route it is now following. The same route is never fetched again within 15 km, and a failed fetch is retried less and less often, from every 30 s to every 5 min.

### Local reroute

`StreetReroute.reroute(graph, request)` on both platforms.

- **Start:** the driving edges (not nodes: a motorway edge can run kilometres between junctions) within 60 m of the position and no more than 15 m farther than the nearest, travelled on from the projected point in the direction of travel. Above 3 m/s an edge direction more than 60° off the heading is skipped, so the route starts down the road the car is on, not behind it or on the road it just left.
- **Search:** edge-based Dijkstra (state = directed edge), so turn restrictions and U-turns can be costed. U-turns cost 60 s and are allowed only at dead ends. Cost is time: edge length over its speed (the tagged `maxspeed`, else the road class's default, below).
- **Targets:** the destination node, and every graph node within 15 m of the old route ahead of the position. Reaching a rejoin node costs the drive there, a 4 s turn when it turns onto the route, and the old route's remaining time from that point (scaled from the segment's planned duration). A rejoin is only usable when turning onto the route there is no sharper than 135°, so it never means turning back. The cheapest target wins; a drive to the destination that meets the old route on the way follows the old route from the first such node.
- **Result:** the local path, then the old route from the rejoin point. Maneuvers come from `StreetRouter.maneuvers` for the local part, a turn onto the old route's street at the rejoin, then the old route's remaining instructions (lanes, exits and all). The old route's edge attributes past the rejoin are kept, so speed limits and tunnels stay known offline; those of the local part and the hazards wait for the server's route.
- **Budget:** the search runs off the main thread and stops at 30 min of cost. On a 20 km × 2 km grid (8.2 k edges, about what a 20 km urban corridor carries) the reroute takes 18 ms on the JVM (Android unit tests) and 60–65 ms in a Debug build on the iOS simulator; a release build on a phone should be well under 100 ms.

### The server's route takes over

The server's route always replaces the local one when it arrives, without stopping speech: it knows the traffic, and it carries the speed limits, tunnels, lanes and hazards a local route can't. Along the same streets the driver sees no change.

It is dropped only when the driver has already gone past where it leaves the local route: their last fix is farther from it than 60 m plus the 8 s lead a server reroute starts with.

### Off route, faster

The detector (`OffRoute.kt`, `OffRoute.swift`) gains a **turned off** rule for driving: above 6 m/s, with the course more than 50° off the bearing of the route 30 m ahead of the match (`courseErrorAhead`, which a missed turn points away from) and the offset outside the snap radius and growing for 2 fixes in a row, the car has left the route. It doesn't apply inside a maneuver's zone (40 m), so a turn taken a little early or a cut corner isn't a false alarm. Walking and cycling don't use it.

| At 11 m/s, 1 fix a second | Before | After |
|---|---|---|
| Driving straight on past a right turn | 6 s (66 m) | 3 s (33 m) |
| Turning left where the route turns right | 4 s | 3 s |
| Taking the turn as planned | never off route | never off route |

From the wrong turn to the corridor route on screen takes the same 3 s plus at most one 250 ms progress tick, because the local reroute answers inside that tick (`CorridorRerouteTest.kt`). Before, it was the detection time plus the server's round trip, and nothing at all with no connection.

## The corridor package

`POST /offline/corridor` (Parchment) → `POST /route/corridor` (Barrelman). The body is the remaining route:

```json
{ "geometry": [{ "lat": 35.22, "lng": -80.84 }, …], "radius": 1000, "majorRadius": 2000, "destinationRadius": 1500 }
```

- `geometry`: up to 5000 points; the server thins it to a point every 25 m and keeps the first 80 km.
- `radius` (250–2000 m, default 1000): every drivable way within it.
- `majorRadius` (at least `radius`, at most 5000, default 2000): motorway, trunk, primary, secondary and tertiary roads (and their links) within it.
- `destinationRadius` (250–5000, default 1500): every drivable way this close to the last point.

The answer is the offline streets package (21) with `profile: "driving"` and a `restrictions` array:

- **Edges** carry only drivable ways: not footways, paths, cycleways, steps, tracks, bridleways, `access=private|no`, `motorcar`/`motor_vehicle` (or, untagged, `vehicle`) `=no|private`, `oneway=reversible|alternating`, nor `service=driveway|parking_aisle|drive-through`.
- **Flags** (`STREET_FLAGS`, new bits):
  - `CAR` (256): cars may drive the edge.
  - `CAR_FORWARD_ONLY` (512) and `CAR_BACKWARD_ONLY` (1024): `oneway=yes|-1`, roundabouts, and motorways by default.
  - Road class in bits 11–14 (`ROAD_CLASS_SHIFT`): 1 motorway, 2 trunk, 3 primary, 4 secondary, 5 tertiary, 6 unclassified, 7 residential, 8 living street, 9 service, 10 a link road, 0 anything else.
  - `maxspeed` in km/h in bits 15–22 (`MAXSPEED_SHIFT`), 0 when untagged or unparseable; mph is converted.
- **Restrictions:** flat records of 3: from edge, to edge, kind (0 = no, 1 = only). The via node is the node the two edges share. Read from OSM `type=restriction` relations with a via node (via-way restrictions are skipped), honouring `restriction:motorcar` and `except=motorcar`. Barrelman's import keeps them in a new `turn_restrictions` table (`update-osm.sh` creates it empty on an existing database); until an area is fully re-imported the array is empty and the router honours one-ways only.
- **Default speeds** (km/h) when `maxspeed` is missing: motorway 105, trunk 85, primary 65, secondary 55, tertiary 45, unclassified 40, residential 30, living street 10, service 15, link 45, other 30.

Old clients ignore the new bits and fields; walk and bike packages are unchanged.

### Size budget

The budget is 300 KB gzipped for a 20 km urban drive, small enough to fetch over a weak connection in the time it takes to pull away. Measured with the builder on OSM data for a drive from uptown Charlotte towards Ballantyne:

| Corridor | radius / major / destination (m) | Edges | Nodes | Restrictions | JSON | Gzipped |
|---|---|---|---|---|---|---|
| First 20 km | 1000 / 2000 / 1500 (default) | 8,539 | 6,945 | 150 | 529 KB | 195 KB |
| First 20 km | 500 / 1500 / 1500 | 5,554 | 4,536 | 119 | 362 KB | 135 KB |
| Whole 27 km route | 1000 / 2000 / 1500 | 10,670 | 8,635 | 165 | 679 KB | 249 KB |

The defaults fit the budget. A route longer than 80 km gets its first 80 km, and the app fetches the next stretch once the corridor ends less than 60 km ahead.

The web's street-graph decoder keeps flags in a `Uint16Array`, which would drop the road class and speed bits; the web doesn't load driving packages, so this only matters if it ever does.

## Files

| | Barrelman | Parchment server | Android | iOS |
|---|---|---|---|---|
| Builder | `lib/offline/street-graph.ts` (`carFlags`, restrictions), `lib/offline/corridor.ts`, `services/offline-packages.service.ts` (`buildCorridorPackage`), `import/osm2pgsql-flex.lua` (`turn_restrictions`) | | | |
| Endpoint | `routes/offline.ts` `POST /route/corridor` | `controllers/offline/offline.controller.ts` `POST /offline/corridor` | | |
| Graph and router | | | `lib/offline/streets/StreetGraph.kt`, `StreetRouter.kt` (`Profile.Driving`), `StreetReroute.kt` | `lib/offline/streets/StreetGraph.swift`, `StreetRouter.swift`, `StreetReroute.swift` |
| Trip corridor | | | `services/guidance/CorridorService.kt`, `stores/guidance/TripCorridor.kt`, `lib/guidance/CorridorReroute.kt` | `services/guidance/CorridorService.swift`, `stores/guidance/TripCorridor.swift`, `lib/guidance/CorridorReroute.swift` |
| Off route | | | `core/…/lib/guidance/OffRoute.kt` | `ParchmentKit/lib/guidance/OffRoute.swift` |
| Test server | | `scripts/native-test-server/fixtures/corridor.ts` (`POST /offline/corridor`) | | |

## Needs a real drive

- The turned-off rule against real GPS through junctions, slip roads and parallel service roads: false alarms per hour of driving.
- How the swap from the local to the server route looks and sounds in Android Auto and CarPlay.
- Corridor fetch time on a cellular connection at the start of a drive.

## parchment-docs

- The `/offline/corridor` endpoint and the driving flags on the streets package (API reference).
- Rerouting in the guidance guide: instant reroutes after a wrong turn, and that they work without a connection inside the corridor.
