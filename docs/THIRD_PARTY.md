# Terceiros e licenças

## Cloudburst Protocol

- artifacts: `org.cloudburstmc.protocol:bedrock-codec` e `org.cloudburstmc.protocol:bedrock-connection`.
- versão fixada: `3.0.0.Beta15-20261214.154523-9`.
- license: Apache License 2.0.
- uso: serializers, definições, helpers, pipeline de conexão e validação JWT do protocolo Bedrock 2259.
- projeto: https://github.com/CloudburstMC/Protocol

## Cloudburst NetherNet

- artifact: `org.cloudburstmc.netty:netty-transport-nethernet`.
- versão fixada: `2.0.0.CR6-20261216.102519-32`.
- license: Apache License 2.0.
- uso: signaling HTTP, WebRTC/data channels e transporte NetherNet.
- projeto: https://github.com/CloudburstMC/Network

## libdatachannel Java

- artifacts: `dev.opencollab:libdatachannel-java` e `libdatachannel-java-arch-detect`.
- versão: `0.24.6.0-20261211.180842-17`.
- license: MIT.
- uso: native WebRTC runtime carregado pelas bibliotecas Cloudburst.
- projeto: https://github.com/opencollab-incubator/libdatachannel-java

## Gson

- artifact: `com.google.code.gson:gson:2.13.2`.
- license: Apache License 2.0.
- uso: manifests Java/PHP, Resource/Behavior Packs e mensagens JSON das pontes.
- projeto: https://github.com/google/gson

## snappy-java

- artifact: `org.xerial.snappy:snappy-java:1.1.10.7`.
- license: Apache License 2.0.
- uso: compressão e descompressão Snappy raw dos batches Bedrock.
- projeto: https://github.com/xerial/snappy-java

## QuickJS WASM Java

- artifact: `io.github.stefanrichterhuber:quickjs-wasm-java:1.4.0`.
- license: MIT.
- uso: executa QuickJS via WebAssembly e Chicory, com chamadas Java ↔ JavaScript e limites de execução; não requer runtime JavaScript externo nem uma biblioteca nativa do sistema.
- projeto: https://github.com/StefanRichterHuber/quickjs-wasm-java

## PHP CLI

O runtime executa um PHP CLI externo como processo. O binário não é versionado nem redistribuído neste repositório. Os testes locais podem selecionar o executável por `PHP_BINARY`; o CI instala o PHP antes do build.

## Referência de protocolo

Os schemas públicos da Mojang foram consultados durante o desenvolvimento para conferir os 244 IDs do protocolo 2259. Seus arquivos JSON não são copiados para este repositório. A lista de IDs no teste é apenas dados de cobertura e não contém implementações dos schemas.
