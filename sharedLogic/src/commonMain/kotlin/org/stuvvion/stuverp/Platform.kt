package org.stuvvion.stuverp

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
