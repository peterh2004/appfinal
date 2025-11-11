package com.example.trailquest.model

data class Challenge(
    val id: Long = 0,
    val title: String,
    val description: String,
    val bannerUri: String? = null,
    val introVideoUri: String? = null
)

data class Checkpoint(
    val id: Long = 0,
    val challengeId: Long,
    val lat: Double,
    val lng: Double,
    val radiusM: Double,
    val ord: Int,                 // order in the route (0-based)
    val title: String? = null,    // checkpoint-specific title
    val description: String? = null, // checkpoint-specific description
    val photoUri: String? = null, // optional checkpoint photo path/URI
    val videoUri: String? = null  // optional checkpoint video path/URI
)

data class Visit(
    val id: Long = 0,
    val challengeId: Long,
    val checkpointId: Long,
    val photoBytes: ByteArray? = null,
    val visitedAt: Long = System.currentTimeMillis()
)

data class User(
    val id: Long = 0,
    val email: String,
    val password: String, // demo only
    val displayName: String = ""
)
