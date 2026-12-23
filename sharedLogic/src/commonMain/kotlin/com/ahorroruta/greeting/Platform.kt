package com.ahorroruta.greeting

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
