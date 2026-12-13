plugins {
    id("neodesk.jvm.domain")
}

dependencies {
    implementation(libs.javax.inject)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)
}
