# World generation and storage

The overworld uses deterministic seeded terrain rather than a single flat platform. The surface
height varies smoothly; generated terrain has grass, dirt and stone strata, a bedrock floor and
sparse underground cavities. Terrain is evaluated lazily from coordinates, avoiding allocation of
every block in untouched chunks.

The protocol-2259 serializer now emits 24 vertical subchunks (-64 through 319) and serializes the
authoritative block state at every position. Block-state hashes are resolved from BedrockExtractor's
palette. Unknown non-air states fall back to stone rather than sending an invalid runtime ID.

World files use PTW2 and persist the seed plus explicit block edits. PTW1 remains readable and is
upgraded on the next save. Generated terrain is reproducible from the seed and is not duplicated.

Lighting propagation, skylight/block-light arrays, heightmap data, biome noise, block entities,
and incremental chunk/subchunk persistence remain separate work and are not claimed complete.
