package com.example.trailquest.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class AppDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VER) {

    override fun onCreate(db: SQLiteDatabase) {
        // Users
        db.execSQL(
            """
            CREATE TABLE users(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                email TEXT UNIQUE NOT NULL,
                password TEXT NOT NULL,
                displayName TEXT
            )
            """.trimIndent()
        )

        // Challenges (challenge-level media)
        db.execSQL(
            """
            CREATE TABLE challenges(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                description TEXT,
                bannerUri TEXT,
                introVideoUri TEXT
            )
            """.trimIndent()
        )

        // Checkpoints with per-CP metadata
        db.execSQL(
            """
            CREATE TABLE checkpoints(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                challengeId INTEGER NOT NULL,
                lat REAL NOT NULL,
                lng REAL NOT NULL,
                radiusM REAL NOT NULL,
                ord INTEGER NOT NULL,
                title TEXT,
                description TEXT,
                photoUri TEXT,
                videoUri TEXT,
                FOREIGN KEY(challengeId) REFERENCES challenges(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        // Visits (kept for potential extension / progress)
        db.execSQL(
            """
            CREATE TABLE visits(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                challengeId INTEGER,
                checkpointId INTEGER,
                photoBytes BLOB,
                visitedAt INTEGER
            )
            """.trimIndent()
        )

        // Seed a demo user (optional but matches earlier code)
        val cv = ContentValues().apply {
            put("email", "demo@demo.com")
            put("password", "demo1234")
            put("displayName", "Demo User")
        }
        db.insert("users", null, cv)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // For this project, simplest is to drop + recreate.
        db.execSQL("DROP TABLE IF EXISTS visits")
        db.execSQL("DROP TABLE IF EXISTS checkpoints")
        db.execSQL("DROP TABLE IF EXISTS challenges")
        db.execSQL("DROP TABLE IF EXISTS users")
        onCreate(db)
    }

    companion object {
        const val DB_NAME = "trailquest.db"
        const val DB_VER = 2 // bumped because schema changed
    }
}
