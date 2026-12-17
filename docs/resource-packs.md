# Resource Packs and Behavior Packs

PowerTodiumX offers Bedrock resource and behavior packs during the login resource-pack negotiation. The implementation follows the split stack used by Bedrock and the loader/manager model used by PowerNukkitX and PocketMine-MP.

## Supported inputs

Place packs in the configured directories:

- `resource_packs/`: visual/resource packs.
- `examples/behavior_packs/` (or the path passed to `--behavior-packs`): behavior/data packs.

The loader accepts:

- `.zip` and `.mcpack` archives;
- `.mcaddon` containers containing nested `.mcpack` files;
- unpacked pack directories containing a root `manifest.json`.

The manifest header UUID and version are validated. Modules with `data`, `script` or `javascript` types are classified as behavior packs; other packs are treated as resource packs. Duplicate UUIDs and invalid archives/manifests are skipped with a warning.

For ZIPs with a single wrapping directory, the archive is normalized so that `manifest.json` is at its root before the server computes the SHA-256 and serves the file.

## Resource stack configuration

On first startup, PowerTodiumX creates `resource_packs/resource_packs.yml`:

```yaml
force_resources: false
resource_stack:
  - ui.mcpack
behavior_stack:
  - PowerTodiumDemo
```

Stack entries may be the source filename/directory name or the pack UUID. Unlisted packs are appended in discovery order. Manifest UUID dependencies are ordered before their dependent packs where possible. Missing dependencies are ignored; dependency cycles preserve a safe deterministic order.

The `force_resources` setting requires players to accept the server's packs. It can also be enabled from the command line.

## Running

```bash
gradle :server:run --args="--data-dir=gamedata --resource-packs-dir=resource_packs"
```

To require acceptance:

```bash
gradle :server:run --args="--data-dir=gamedata --resource-packs-dir=resource_packs --require-resource-packs"
```

To load the sample behavior pack and expose it to clients:

```bash
gradle :server:run --args="--data-dir=gamedata --behavior-packs=examples/behavior_packs"
```

Transfer chunk size is configurable between 1 KiB and 1 MiB (default 256 KiB):

```bash
gradle :server:run --args="--data-dir=gamedata --resource-pack-chunk-size=262144"
```

## Encryption keys

For a pack archive named `ui.mcpack`, an optional sibling file named `ui.mcpack.key` may contain its 32-byte content key. For an unpacked pack directory named `MyPack`, use `MyPack.key`. The key is passed to the Bedrock client in pack metadata; PowerTodiumX does not decrypt or re-encrypt pack files.

## Transfer lifecycle

1. The server advertises each pack's UUID, semantic version, compressed archive size, script/addon flags and pack metadata.
2. The client reports the packs it needs.
3. The server sends `ResourcePackDataInfoPacket` with the chunk size, chunk count, file size, SHA-256 and pack type.
4. Each `ResourcePackChunkRequestPacket` is validated against pack UUID, version and chunk index.
5. The requested bytes are sent in `ResourcePackChunkDataPacket` with the correct offset.
6. After downloads finish, the server sends the behavior pack list and resource pack list in their separate stack fields.
7. A required-pack cancellation disconnects the client; optional packs may be declined.

Unknown pack IDs, mismatched versions and out-of-range chunk indexes are rejected. The server bounds the configured chunk size to avoid unbounded per-packet allocations.

## Current boundaries

This is the archive loader and network transfer foundation, not a full Bedrock Add-On runtime. It does not currently provide PHAR/JAR pack loaders, pack file decryption/re-encryption, per-world pack stacks, full pack dependency/version solving, or client-side script execution. Hot reload updates the manager and CDN immediately for new sessions; already-connected clients do not renegotiate their pack stack. The built-in server-side behavior function runtime supports only its documented command subset. A pack being transferred successfully does not guarantee its JSON components, textures, geometry, Molang or scripts are supported by PowerTodiumX.

## CDN hosting

Set a public base URL and bind port in `resource_packs/resource_packs.yml`:

```yaml
cdn_url: "https://cdn.example.com"
cdn_bind: "0.0.0.0"
cdn_port: 8088
```

PowerTodiumX starts a read-only HTTP endpoint at `/packs/{uuid}/{version}` and advertises that URL in Bedrock pack metadata. Put TLS in front of this endpoint with a reverse proxy (Caddy, nginx or a CDN); do not expose a plaintext HTTP endpoint to the public Internet. The endpoint supports GET/HEAD, ETags and immutable caching. Pack URLs are versioned, so publish a new pack version when changing contents.

The CDN is optional. When `cdn_url` is empty, the normal Bedrock chunk-request transfer is used.

## Hot reload and PHP API

`ResourcePackManager.reload()` rescans the configured directories and reapplies YAML stack order, subpack selections and CDN metadata. Existing connected players keep the pack stack negotiated at login; the new stack is used for subsequent connections. PHP plugins can call:

```php
use pocketmine\resourcepacks\ResourcePackAPI;

$count = ResourcePackAPI::reload();
$packs = ResourcePackAPI::getPacks();
```

## Subpacks

Select a subpack by pack source filename or directory name:

```yaml
subpacks:
  "ui.mcpack": "hd"
```

PowerTodiumX passes the selected subpack name in pack metadata and in the Bedrock pack stack. The server does not generate or validate subpack variants; they must already exist in the pack archive.