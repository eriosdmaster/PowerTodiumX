# Bedrock protocol coverage

## Target

- Game version: Minecraft Bedrock 1.26.70
- Network protocol: 2259
- Transport: NetherNet (SCTP-based transport; no RakNet listener is used)

The authoritative wire definitions for this target are published in the Mojang
Bedrock Protocol Documentation release `v1.26.70`:
https://github.com/Mojang/bedrock-protocol-docs/releases/tag/v1.26.70

## Codec coverage versus server gameplay support

PowerTodiumX uses the `org.powernukkitx.protocol:bedrock-codec` v2259 codec
for packet decoding and encoding. The codec supplies the versioned packet
classes and wire serializers for the protocol packet catalog. Incoming
packets are decoded through that codec before reaching the server dispatcher.

This is deliberately different from claiming that every packet has gameplay
semantics implemented. A packet can be correctly decoded while its gameplay
handler is still pending. Unhandled decoded packets are observable through the
dispatcher fallback and must not be silently interpreted as successful actions.

## Implemented transport/session path

- NetherNet child-channel ingress
- RequestNetworkSettings and NetworkSettings (protocol 2259)
- Login envelope and Xbox identity verification
- Server-to-client and client-to-server encryption handshake
- Resource pack information/stack response flow for an empty required-pack set
- StartGame bootstrap and initial chunk stream
- RequestChunkRadius handling

## Packet families requiring gameplay handlers

The versioned codec covers the wire representation, while server-side
semantics are progressively connected for:

- Player movement, input, and authoritative corrections
- Actor spawn, metadata, attributes, motion, and removal
- Blocks, block entities, subchunks, and world interaction
- Inventory transactions, item stacks, containers, and crafting
- Chat, commands, command suggestions, and permissions
- Forms, scoreboards, boss bars, maps, and education features
- Resource-pack transfer for non-empty packs and chunked downloads
- Emotes, animations, sounds, particles, camera, and client settings
- Telemetry, matchmaking, editor, and newer optional feature packets

Unsupported gameplay requests must be rejected or ignored according to the
packet's protocol semantics; they must never be acknowledged as successful
without applying the corresponding server-side state change.

## Compatibility policy

Protocol IDs and fields are versioned. Do not copy packet IDs or layouts from
older Bedrock versions into the 1.26.70 profile. A protocol update must update
the codec dependency, profile metadata, and packet-level regression tests
together. The 1.26.70 stable release uses protocol 2259; 1.26.71 also uses
2259 and reports no packet schema changes.
