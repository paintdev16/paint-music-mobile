package com.example.paintmusic

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
