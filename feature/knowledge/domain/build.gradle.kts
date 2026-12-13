plugins {
    id("neodesk.jvm.domain")
}

dependencies {
    implementation(project(":core:domain"))
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
}
