import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":sharedUI"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.java.keyring)
    testImplementation(libs.kotlin.testJunit)
}

// Mismas propiedades que Android: -Pstuvvion.env=dev|qa|prod, -Pstuvvion.<env>.authBaseUrl y -Pstuvvion.<env>.apiBaseUrl.
// Quedan dentro del instalador; son URLs públicas, nunca secretos.
val appEnv = (findProperty("stuvvion.env") as String?) ?: "dev"
fun envUrl(name: String, dev: String): String = (findProperty("stuvvion.$appEnv.$name") as String?) ?: if (appEnv == "dev") dev else ""
val authUrl = envUrl("authBaseUrl", "http://localhost:8080")
val apiUrl = envUrl("apiBaseUrl", "http://localhost:8082")

compose.desktop {
    application {
        mainClass = "org.stuvvion.stuverp.desktop.MainKt"
        jvmArgs("-Dstuvvion.environment=$appEnv", "-Dstuvvion.authBaseUrl=$authUrl", "-Dstuvvion.apiBaseUrl=$apiUrl")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "STUVVION ERP"
            packageVersion = (findProperty("stuvvion.versionName") as String?) ?: "1.0.0"
            description = "STUVVION ERP"
            vendor = "STUVVION"
            // jdk.crypto.ec: TLS con curvas elípticas. jdk.unsupported y java.management: Compose y la biblioteca del llavero.
            modules("java.logging", "java.management", "java.naming", "java.sql", "jdk.crypto.ec", "jdk.unsupported")
            windows {
                iconFile.set(file("icons/icon.ico"))
                menuGroup = "STUVVION"
                shortcut = true
                dirChooser = true
                perUserInstall = true // no pide permisos de administrador
                upgradeUuid = "0469872d-9cf8-4904-8e03-f32f647707bd" // no cambiar: así una versión nueva reemplaza a la anterior
            }
            macOS {
                iconFile.set(file("icons/icon.icns"))
                bundleID = "org.stuvvion.stuverp"
                // Firma y notarización: -Pcompose.desktop.mac.sign=true y -Pcompose.desktop.mac.signing.identity=…
            }
            linux { iconFile.set(file("icons/icon.png")) }
        }
    }
}
