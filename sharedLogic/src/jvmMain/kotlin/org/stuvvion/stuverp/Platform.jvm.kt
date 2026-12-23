package org.stuvvion.stuverp

private class JvmPlatform : Platform {
    override val name: String = "${System.getProperty("os.name")} ${System.getProperty("os.version")}"
}

actual fun getPlatform(): Platform = JvmPlatform()
