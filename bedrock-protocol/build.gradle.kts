dependencies {
    implementation("org.powernukkitx.protocol:bedrock-codec:3.0.0.Beta8-SNAPSHOT")
    implementation("io.netty:netty-codec:4.1.130.Final")
    implementation("io.netty:netty-buffer:4.1.130.Final")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.19.2")

    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    testCompileOnly("org.projectlombok:lombok:1.18.42")
    testAnnotationProcessor("org.projectlombok:lombok:1.18.42")
}
