# Chunk generation and persistence

Generated terrain is deterministic from the world seed and lazy-evaluated by coordinates. The
Bedrock v2259 serializer writes the complete 24-subchunk vertical range (-64..319) using the
BedrockExtractor block palette. Explicit block edits and generated-chunk residency are persisted
in per-chunk `.ptc` files with CRC32 checksums; the world metadata contains the seed and chunk index.
Writes use temporary files and atomic replacement. PTW1/PTW2 world metadata remains readable.

The current terrain generator is an initial deterministic overworld generator, not a vanilla
terrain parity implementation. Lighting propagation and protocol light payload serialization,
full biome climate/noise, block entities, structures, and chunk migration are not complete yet.
