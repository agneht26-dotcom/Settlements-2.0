# Settlements 2.0: Roads changelog

The newest first. The mod is in its first alpha.

## 0.1.0-alpha.1 (in development)

### 2026-12-03

Changed
- A new logo in the mods list: a road leading to a walled town.
- The licence is GNU GPL v3.0 (it said "v3.0 or later"), as TongDaWay's, whose road code it builds on; the credits name every ported file.

### 2026-11-11, late night

Added
- Royal roads are lit their whole length: the towns' own lamp post (a dark oak post on a stone foot, an arm over the road with a lantern on a chain) about every 32 blocks, on alternating sides.
- Where a road joins another, a signpost (a spruce post with a blank sign facing the crossing) in the corner it comes in from, and a lamp across the road. Names and ways come later.
- A welcome board where each road reaches a town: two spruce posts with a rail and a blank hanging sign, on the traveller's right as they come in. Names come later.
- Milestones beside the roads: a chiseled stone brick foot, a stone brick post and a blank sign, every 256 blocks along royal roads and every 512 along trade roads. Names and distances come later.

Fixed
- Two brooks close together: the second was left with no bridge, the road running through its water (the first bridge's level part ran onto it).

### 2026-11-11, night

Changed
- Bridges over brooks and streams narrower than 24 blocks: the deck runs on level a few blocks past each bank before the ramps start, so the one big arch springs from the banks, its crown about 8 blocks over the water (was about 4).
- No road crosses water wider than 64 blocks: roads go round wide rivers and lakes, crossing where they narrow; where there is no way round, the road ends at each shore (docks will meet it there later).

Added
- Every pillagers' camp, outpost and fortress is joined by a rough track of its own (trodden earth, gravel and loose stone, no ruts) to the nearest villagers' road, never to another pillagers' track.
- Each track has a "BEWARE! Pillagers ahead" sign on a dark oak post a few blocks in from the road, and another before the pillagers' land, facing the traveller.

Fixed
- Some chunks near bridges were left without their road ("could not build chunk"): a bridge's climate is now read without asking for a chunk not made yet.

### 2026-11-11, late evening

Added
- Every road crosses water up to 64 blocks wide on a stone arch bridge like the towns' own: its deck high over the water (8 blocks under it, more over wider rivers) on long ramps, a wide arch in the middle of a river for boats, piers with lanterns and benches in the parapet, lanterns at its ends and middle; brooks too (your picks: no fords, no timber bridges on the roads). The stone is weathered like the towns' bridges: cracked and mossy stone bricks, deepslate bricks in cold lands, sandstone in hot ones.
- Two streams close together are crossed by one bridge, its deck level between them.

Changed
- Roads keep to one bank of a winding brook rather than bridge it again and again.
- Trees no longer grow on the roads' bridges.

### 2026-11-11, evening

Added
- Roads are built into the world as it generates: paved by class (royal roads in stone bricks, trade roads in cobble and gravel, lanes in dirt path, tracks as two ruts) and by climate (sandstone in hot lands), worn toward moss and dirt far from the towns, with verges, earth banks sloping back to the land and low stone retaining walls where the land falls or rises steeply beside the road. Trees are kept off the roads. Bridges come next.
- A reopened world gets its roads at once (they are saved with the world).

Changed
- Royal roads are planned one at a time, so two of them no longer braid along the same valley.
- A road's heights follow the land as the towns will shape it, so it meets a town's ground without a step.
- A road no longer turns back on itself where it starts along a town's own road.

### 2026-11-11, night

Added
- The mod itself: it needs Settlements 2.0 and uses its radius (Settlements 2.0's config, "radius"; this mod's own radius setting is used only without it).
- A "Roads" bar on a new world's loading screen, under the Settlements bar; the screen waits for both.
- No roads are routed yet: they come in the next versions (docs/ROADS.md §11.4).
