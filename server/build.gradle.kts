plugins { application }
dependencies {
 implementation(project(":bedrock-data"))
 implementation(project(":bedrock-protocol"))
 implementation(project(":plugin-api"))
 implementation(project(":script-runtime"))
 implementation("org.cloudburstmc.netty:netty-transport-nethernet:2.0.0.CR6-SNAPSHOT")
 implementation("org.powernukkitx.protocol:bedrock-codec:3.0.0.Beta8-SNAPSHOT")
 implementation("org.bitbucket.b_c:jose4j:0.9.6")
 implementation("com.fasterxml.jackson.core:jackson-databind:2.19.2")
 implementation("org.yaml:snakeyaml:2.4")
 implementation("io.netty:netty-codec:4.1.130.Final")
 runtimeOnly("dev.opencollab:libdatachannel-java-arch-detect:0.24.6.0-20261211.180842-17")
}
application { mainClass.set("org.powertodium.server.PowerTodiumServer") }
