package com.example.ahorroruta

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
