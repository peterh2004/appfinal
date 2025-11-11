package com.example.trailquest.data

import android.content.ContentValues
import android.content.Context
import com.example.trailquest.model.*

class Dao(ctx: Context) {

    private val db = AppDatabase(ctx)

    // region Users

    fun login(email: String, pass: String): User? =
        db.readableDatabase.use { d ->
            d.rawQuery(
                "SELECT id,email,password,displayName FROM users WHERE email=? AND password=?",
                arrayOf(email, pass)
            ).use { c ->
                if (!c.moveToFirst()) return null
                User(
                    id = c.getLong(0),
                    email = c.getString(1),
                    password = c.getString(2),
                    displayName = c.getString(3) ?: ""
                )
            }
        }

    fun signup(email: String, pass: String, displayName: String): Boolean =
        db.writableDatabase.use { d ->
            val v = ContentValues().apply {
                put("email", email)
                put("password", pass)
                put("displayName", displayName)
            }
            d.insert("users", null, v) > 0
        }

    // endregion

    // region Challenges

    fun insertChallenge(
        title: String,
        desc: String,
        bannerUri: String?,
        videoUri: String?
    ): Long =
        db.writableDatabase.use { d ->
            val v = ContentValues().apply {
                put("title", title)
                put("description", desc)
                put("bannerUri", bannerUri)
                put("introVideoUri", videoUri)
            }
            d.insert("challenges", null, v)
        }

    fun listChallenges(): List<Challenge> =
        db.readableDatabase.use { d ->
            d.rawQuery(
                "SELECT id,title,description,bannerUri,introVideoUri FROM challenges ORDER BY id DESC",
                null
            ).use { c ->
                val out = mutableListOf<Challenge>()
                while (c.moveToNext()) {
                    out += Challenge(
                        id = c.getLong(0),
                        title = c.getString(1),
                        description = c.getString(2) ?: "",
                        bannerUri = c.getString(3),
                        introVideoUri = c.getString(4)
                    )
                }
                out
            }
        }

    fun getChallenge(id: Long): Challenge? =
        db.readableDatabase.use { d ->
            d.rawQuery(
                "SELECT id,title,description,bannerUri,introVideoUri FROM challenges WHERE id=?",
                arrayOf(id.toString())
            ).use { c ->
                if (!c.moveToFirst()) return null
                Challenge(
                    id = c.getLong(0),
                    title = c.getString(1),
                    description = c.getString(2) ?: "",
                    bannerUri = c.getString(3),
                    introVideoUri = c.getString(4)
                )
            }
        }

    // endregion

    // region Checkpoints

    fun insertCheckpoint(
        challengeId: Long,
        lat: Double,
        lng: Double,
        radiusM: Double,
        ord: Int,
        title: String? = null,
        description: String? = null,
        photoUri: String? = null,
        videoUri: String? = null
    ): Long =
        db.writableDatabase.use { d ->
            val v = ContentValues().apply {
                put("challengeId", challengeId)
                put("lat", lat)
                put("lng", lng)
                put("radiusM", radiusM)
                put("ord", ord)
                put("title", title)
                put("description", description)
                put("photoUri", photoUri)
                put("videoUri", videoUri)
            }
            d.insert("checkpoints", null, v)
        }

    fun deleteChallenge(id: Long) {
        db.writableDatabase.use { d ->
            // Remove related visits (if you use them)
            d.delete("visits", "challengeId=?", arrayOf(id.toString()))
            // Remove checkpoints for this challenge
            d.delete("checkpoints", "challengeId=?", arrayOf(id.toString()))
            // Remove the challenge itself
            d.delete("challenges", "id=?", arrayOf(id.toString()))
        }
    }


    fun listCheckpoints(challengeId: Long): List<Checkpoint> =
        db.readableDatabase.use { d ->
            d.rawQuery(
                """
                SELECT id,challengeId,lat,lng,radiusM,ord,title,description,photoUri,videoUri
                FROM checkpoints
                WHERE challengeId=?
                ORDER BY ord ASC
                """.trimIndent(),
                arrayOf(challengeId.toString())
            ).use { c ->
                val out = mutableListOf<Checkpoint>()
                while (c.moveToNext()) {
                    out += Checkpoint(
                        id = c.getLong(0),
                        challengeId = c.getLong(1),
                        lat = c.getDouble(2),
                        lng = c.getDouble(3),
                        radiusM = c.getDouble(4),
                        ord = c.getInt(5),
                        title = c.getString(6),
                        description = c.getString(7),
                        photoUri = c.getString(8),
                        videoUri = c.getString(9)
                    )
                }
                out
            }
        }

    // endregion

    // region Visits (optional, used if you keep progress)

    fun addVisit(challengeId: Long, checkpointId: Long, photo: ByteArray?): Long =
        db.writableDatabase.use { d ->
            val v = ContentValues().apply {
                put("challengeId", challengeId)
                put("checkpointId", checkpointId)
                put("photoBytes", photo)
                put("visitedAt", System.currentTimeMillis())
            }
            d.insert("visits", null, v)
        }

    fun countVisits(challengeId: Long): Int =
        db.readableDatabase.use { d ->
            d.rawQuery(
                "SELECT COUNT(*) FROM visits WHERE challengeId=?",
                arrayOf(challengeId.toString())
            ).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }

    // endregion
}
