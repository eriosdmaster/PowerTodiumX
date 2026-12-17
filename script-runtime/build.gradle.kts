dependencies {
    implementation("com.fasterxml.jackson.core:jackson-databind:2.19.2")
    implementation("org.mozilla:rhino:1.8.0")
}


tasks.test {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}
